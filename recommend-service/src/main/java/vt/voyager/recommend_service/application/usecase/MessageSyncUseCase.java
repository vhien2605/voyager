package vt.voyager.recommend_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.stream.Collectors;
import vt.voyager.recommend_service.application.dto.ChangesCursor;
import vt.voyager.recommend_service.application.dto.SourceMessage;
import vt.voyager.recommend_service.application.port.inbound.MessageSyncPort;
import vt.voyager.recommend_service.application.port.outbound.IndexPort;
import vt.voyager.recommend_service.application.port.outbound.MessageSourcePort;
import vt.voyager.recommend_service.domain.aggregate.MessageCopy;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;
import vt.voyager.recommend_service.domain.repository.MessageCopyRepository;
import vt.voyager.recommend_service.domain.repository.SyncMarkRepository;
import vt.voyager.recommend_service.domain.value.MessageRef;

public class MessageSyncUseCase implements MessageSyncPort {
  static final String SOURCE = "messaging-service";
  private static final int PAGE = 500;

  private final MessageSourcePort source;
  private final MessageCopyRepository copies;
  private final SyncMarkRepository marks;
  private final IndexPort index;
  private final Clock clock;
  private final Duration every;
  private final Instant startedAt;

  /**
   * Chỉ một nơi ghi chỉ mục tại một lúc, giữ từ lúc đọc nguồn tới lúc ghi xong. Không có nó thì tin
   * đọc trước khi nhóm bị xoá có thể được ghi sau khi đã xoá cả nhóm, và sống lại.
   */
  private final ReentrantLock writer = new ReentrantLock(true);

  public MessageSyncUseCase(
      MessageSourcePort source,
      MessageCopyRepository copies,
      SyncMarkRepository marks,
      IndexPort index,
      Clock clock,
      Duration every) {
    this.source = source;
    this.copies = copies;
    this.marks = marks;
    this.index = index;
    this.clock = clock;
    this.every = every;
    this.startedAt = clock.instant();
  }

  @Override
  public void sync(Collection<MessageRef> messages) {
    var asked = messages.stream().distinct().toList();
    exclusively(
        () -> {
          var found =
              source.lookup(asked).stream()
                  .collect(Collectors.toMap(SourceMessage::ref, Function.identity()));
          var current = new ArrayList<MessageCopy>(asked.size());
          for (var ref : asked) {
            var message = found.get(ref);
            current.add(message == null ? MessageCopy.removed(ref) : copy(message));
          }
          copies.saveAll(current);
        });
  }

  @Override
  public void removeConversation(UUID conversation) {
    exclusively(() -> copies.removeConversations(List.of(conversation)));
  }

  @Override
  public int reconcile() {
    Instant began = clock.instant();
    var mark = marks.find(SOURCE).orElseGet(() -> SyncMark.unknown(SOURCE));
    boolean rebuild = mark.needsRebuild(began) || !index.exists();
    if (!rebuild && !mark.isDue(began, startedAt, every)) {
      return 0;
    }
    if (rebuild) {
      exclusively(
          () -> {
            // Lưu mốc trống trước khi bỏ chỉ mục: nơi tìm thấy đang dựng lại, không trả kết quả thiếu.
            mark.startRebuild();
            marks.save(mark);
            index.recreate();
          });
    }
    Instant from = mark.readFrom();
    exclusively(() -> copies.removeConversations(source.removedConversations(from)));
    var cursor = new ChangesCursor(from, null);
    int copied = 0;
    while (cursor != null) {
      // Mỗi trang một lượt giữ khoá, để event vẫn được xử lý trong lúc dựng lại.
      writer.lock();
      try {
        var page = source.changes(cursor, PAGE);
        copies.saveAll(page.items().stream().map(MessageSyncUseCase::copy).toList());
        copied += page.items().size();
        cursor = page.next();
      } finally {
        writer.unlock();
      }
    }
    mark.complete(began);
    marks.save(mark);
    return copied;
  }

  private void exclusively(Runnable write) {
    writer.lock();
    try {
      write.run();
    } finally {
      writer.unlock();
    }
  }

  private static MessageCopy copy(SourceMessage message) {
    return MessageCopy.of(message.ref(), message.sentAt(), message.text());
  }

  @Override
  public long purgeDeleted() {
    return index.expungeDeleted();
  }
}
