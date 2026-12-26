package vt.voyager.recommend_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.stream.Collectors;
import vt.voyager.recommend_service.application.port.inbound.PersonSyncPort;
import vt.voyager.recommend_service.application.port.outbound.PersonIndexPort;
import vt.voyager.recommend_service.application.port.outbound.PersonSourcePort;
import vt.voyager.recommend_service.domain.aggregate.PersonCopy;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;
import vt.voyager.recommend_service.domain.repository.PersonCopyRepository;
import vt.voyager.recommend_service.domain.repository.SyncMarkRepository;

/** Giữ chỉ mục người khớp với user-service, theo khuôn của {@link PostSyncUseCase}. */
public class PersonSyncUseCase implements PersonSyncPort {
  static final String SOURCE = "user-service";
  /** Lần cuối thấy service và Elasticsearch đều chạy. */
  private static final String SEEN = SOURCE + ".seen";

  private static final int PAGE = 500;

  private final PersonSourcePort source;
  private final PersonCopyRepository copies;
  private final SyncMarkRepository marks;
  private final PersonIndexPort index;
  private final Clock clock;
  private final Duration every;
  private final Duration outage;

  /**
   * Chỉ một nơi ghi chỉ mục tại một lúc, giữ từ lúc đọc nguồn tới lúc ghi xong. Không có nó thì nơi
   * đọc trước ghi sau đè tên cũ lên tên mới (lost update).
   */
  private final ReentrantLock writer = new ReentrantLock(true);

  /** Số lần chỉ mục được tạo lại, chỉ đọc và đổi khi giữ {@link #writer}. */
  private int created;

  private volatile boolean rereadWanted;

  public PersonSyncUseCase(
      PersonSourcePort source,
      PersonCopyRepository copies,
      SyncMarkRepository marks,
      PersonIndexPort index,
      Clock clock,
      Duration every,
      Duration outage) {
    this.source = source;
    this.copies = copies;
    this.marks = marks;
    this.index = index;
    this.clock = clock;
    this.every = every;
    this.outage = outage;
  }

  @Override
  public void refresh(List<UUID> ids) {
    var asked = ids.stream().distinct().toList();
    writer.lock();
    try {
      ensureIndex();
      var found =
          source.lookup(asked).stream()
              .collect(Collectors.toMap(PersonCopy::id, Function.identity()));
      var current = new ArrayList<PersonCopy>(asked.size());
      for (UUID id : asked) {
        current.add(found.containsKey(id) ? found.get(id) : PersonCopy.removed(id));
      }
      copies.saveAll(current);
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
      // Mỗi trang một lượt giữ khoá, để event vẫn được xử lý trong lúc đọc.
      writer.lock();
      try {
        var page = source.page(after, PAGE);
        copies.saveAll(page.items());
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
}
