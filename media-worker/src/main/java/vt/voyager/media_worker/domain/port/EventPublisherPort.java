package vt.voyager.media_worker.domain.port;

import vt.voyager.media_worker.domain.event.DomainEvent;
import vt.voyager.media_worker.domain.value.Requester;

public interface EventPublisherPort {
  /** Ghi vào outbox trong cùng transaction với thay đổi dữ liệu. */
  void publish(DomainEvent event);

  /** Như trên, cho kết quả file của tin nhắn hay bài viết: chỉ {@code requester} nhận. */
  void publish(DomainEvent event, Requester requester);
}
