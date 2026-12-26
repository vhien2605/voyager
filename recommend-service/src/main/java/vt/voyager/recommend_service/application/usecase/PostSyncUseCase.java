package vt.voyager.recommend_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import vt.voyager.recommend_service.application.dto.IndexCommand;
import vt.voyager.recommend_service.application.dto.PostChange;
import vt.voyager.recommend_service.application.dto.SourcePost;
import vt.voyager.recommend_service.application.port.inbound.PostSyncPort;
import vt.voyager.recommend_service.application.port.outbound.IndexReplyPort;
import vt.voyager.recommend_service.application.port.outbound.PostIndexPort;
import vt.voyager.recommend_service.application.port.outbound.PostSourcePort;
import vt.voyager.recommend_service.domain.aggregate.PostCopy;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;
import vt.voyager.recommend_service.domain.repository.PostCopyRepository;
import vt.voyager.recommend_service.domain.repository.SyncMarkRepository;
import vt.voyager.recommend_service.domain.value.IndexFailure;

public class PostSyncUseCase implements PostSyncPort {
  static final String SOURCE = "community-service";
  /** Lần cuối thấy service và Elasticsearch đều chạy. */
  private static final String SEEN = SOURCE + ".seen";

  private static final int PAGE = 500;

  private final PostSourcePort source;
  private final PostCopyRepository copies;
  private final SyncMarkRepository marks;
  private final PostIndexPort index;
  private final IndexReplyPort replies;
  private final Clock clock;
  private final Duration every;
  private final Duration outage;

  /**
   * Chỉ một nơi ghi chỉ mục tại một lúc, giữ từ lúc đọc nguồn tới lúc ghi xong. Không có nó thì nơi
   * đọc trước ghi sau đè số người cũ lên bản cùng phiên bản (lost update).
   */
  private final ReentrantLock writer = new ReentrantLock(true);

  /** Số lần chỉ mục được tạo lại, chỉ đọc và đổi khi giữ {@link #writer}. */
  private int created;

  private volatile boolean rereadWanted;

  public PostSyncUseCase(
      PostSourcePort source,
      PostCopyRepository copies,
      SyncMarkRepository marks,
      PostIndexPort index,
      IndexReplyPort replies,
      Clock clock,
      Duration every,
      Duration outage) {
    this.source = source;
    this.copies = copies;
    this.marks = marks;
    this.index = index;
    this.replies = replies;
    this.clock = clock;
    this.every = every;
    this.outage = outage;
  }

  @Override
  public List<Integer> publish(List<IndexCommand> commands) {
    var found = new HashMap<UUID, SourcePost>();
    var read = new HashSet<UUID>();
    var tried = new HashSet<UUID>();
    var failures = new HashMap<UUID, IndexFailure>();
    writer.lock();
    try {
      ensureIndex();
      lookup(ids(commands, false), found, read, tried);
      // Lệnh đã hỏng thì hỏi riêng, để một bài làm nguồn lỗi hay treo không kéo theo bài khác. Hỏng
      // hai lần liền là nguồn đang ngừng: phần còn lại chờ lượt sau.
      int failedInRow = 0;
      for (UUID id : ids(commands, true)) {
        if (failedInRow < 2 && !tried.contains(id)) {
          failedInRow = lookup(List.of(id), found, read, tried) ? 0 : failedInRow + 1;
        }
      }
      var current = new ArrayList<PostCopy>(read.size());
      var done = new HashSet<UUID>();
      for (var command : commands) {
        UUID id = command.postId();
        if (read.contains(id) && done.add(id)) {
          var post = found.get(id);
          current.add(post == null ? PostCopy.removed(id, command.version()) : copy(post));
        }
      }
      failures.putAll(copies.saveAll(current, true));
    } catch (RuntimeException e) {
      // Không ghi được gì: thử lại mọi lệnh.
      return IntStream.range(0, commands.size()).boxed().toList();
    } finally {
      writer.unlock();
    }
    var skipped = new ArrayList<Integer>();
    var failed = new ArrayList<Integer>();
    for (int i = 0; i < commands.size(); i++) {
      var command = commands.get(i);
      UUID id = command.postId();
      if (!tried.contains(id)) {
        skipped.add(i);
      } else if (!read.contains(id) || !answered(command, found.containsKey(id), failures.get(id))) {
        failed.add(i);
      }
    }
    // Lệnh chưa được hỏi đứng trước, để thứ tự xoay vòng.
    skipped.addAll(failed);
    return skipped;
  }

  private boolean answered(IndexCommand command, boolean exists, IndexFailure failure) {
    try {
      if (failure == null) {
        // Bài không còn: bản sao đã xoá, không ai chờ câu trả lời.
        if (exists) {
          replies.completed(command.postId(), command.version());
        }
        return true;
      }
      if (failure == IndexFailure.TEMPORARY) {
        return false;
      }
      replies.rejected(command.postId(), command.version(), failure);
      return true;
    } catch (RuntimeException e) {
      return false;
    }
  }

  private static List<UUID> ids(List<IndexCommand> commands, boolean retried) {
    return commands.stream()
        .filter(it -> it.retried() == retried)
        .map(IndexCommand::postId)
        .distinct()
        .toList();
  }

  private boolean lookup(
      List<UUID> ids, Map<UUID, SourcePost> found, Set<UUID> read, Set<UUID> tried) {
    if (ids.isEmpty()) {
      return true;
    }
    tried.addAll(ids);
    try {
      source.lookup(ids).forEach(it -> found.put(it.id(), it));
      read.addAll(ids);
      return true;
    } catch (RuntimeException e) {
      return false;
    }
  }

  @Override
  public void refresh(List<PostChange> changes) {
    var removals = new HashMap<UUID, Long>();
    for (var change : changes) {
      if (change.removedVersion() != null) {
        removals.merge(change.postId(), change.removedVersion(), Math::max);
      }
    }
    var asked = changes.stream().map(PostChange::postId).distinct().toList();
    writer.lock();
    try {
      ensureIndex();
      var found =
          source.lookup(asked).stream()
              .collect(Collectors.toMap(SourcePost::id, Function.identity()));
      var current = new ArrayList<PostCopy>(asked.size());
      for (UUID id : asked) {
        var post = found.get(id);
        if (post != null) {
          current.add(copy(post));
        } else if (removals.containsKey(id)) {
          current.add(PostCopy.removed(id, removals.get(id)));
        }
      }
      save(current);
    } finally {
      writer.unlock();
    }
  }

  @Override
  public void requestReread() {
    rereadWanted = true;
  }

  @Override
  public synchronized int reconcile() {
    Instant now = clock.instant();
    if (marks.find(SEEN).filter(it -> it.isDue(now, Instant.EPOCH, outage)).isPresent()) {
      rereadWanted = true;
    }
    var mark = marks.find(SOURCE).orElseGet(() -> SyncMark.unknown(SOURCE));
    if (!rereadWanted && !mark.isDue(now, Instant.EPOCH, every) && index.exists()) {
      seen();
      return 0;
    }
    rereadWanted = false;
    try {
      int copied = reread();
      seen();
      return copied;
    } catch (RuntimeException e) {
      rereadWanted = true;
      throw e;
    }
  }

  private int reread() {
    int before;
    writer.lock();
    try {
      ensureIndex();
      before = created;
    } finally {
      writer.unlock();
    }
    Instant began = clock.instant();
    UUID after = null;
    int copied = 0;
    do {
      // Mỗi trang một lượt giữ khoá, để lệnh và event vẫn được xử lý trong lúc đọc.
      writer.lock();
      try {
        var page = source.page(after, PAGE);
        save(page.items().stream().map(PostSyncUseCase::copy).toList());
        copied += page.items().size();
        after = page.next();
      } finally {
        writer.unlock();
      }
    } while (after != null);
    copies.removeWrittenBefore(began);
    writer.lock();
    try {
      // Chỉ mục bị tạo lại giữa chừng thì lượt này thiếu: không đánh dấu là xong.
      if (before == created) {
        var mark = SyncMark.unknown(SOURCE);
        mark.complete(began);
        marks.save(mark);
      }
    } finally {
      writer.unlock();
    }
    return copied;
  }

  private void seen() {
    marks.save(SyncMark.restore(SEEN, clock.instant()));
  }

  /** Gọi khi đang giữ {@link #writer}. */
  private void ensureIndex() {
    if (index.exists()) {
      return;
    }
    // Lưu mốc trống trước khi tạo: nơi tìm thấy đang dựng lại, không trả kết quả thiếu.
    marks.save(SyncMark.unknown(SOURCE));
    created++;
    index.create();
  }

  private void save(List<PostCopy> current) {
    var failures = copies.saveAll(current, false);
    if (!failures.isEmpty()) {
      throw new IllegalStateException("Không ghi được " + failures.size() + " bản sao");
    }
  }

  private static PostCopy copy(SourcePost post) {
    return PostCopy.of(
        post.id(),
        post.version(),
        post.authorId(),
        post.createdAt(),
        post.visibility(),
        post.published(),
        post.broken(),
        post.shared(),
        post.people(),
        post.live(),
        post.draft());
  }

  @Override
  public long purgeDeleted() {
    return index.expungeDeleted();
  }
}
