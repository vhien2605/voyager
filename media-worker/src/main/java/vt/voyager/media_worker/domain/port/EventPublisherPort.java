package vt.voyager.media_worker.domain.port;

import vt.voyager.media_worker.domain.event.DomainEvent;

public interface EventPublisherPort {
  /** Ghi vào outbox trong cùng transaction với thay đổi dữ liệu. */
  void publish(DomainEvent event);
}
