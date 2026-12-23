package vt.voyager.user_service.domain.port;

import vt.voyager.user_service.domain.event.DomainEvent;

public interface EventPublisherPort {
  /** Ghi vào outbox trong cùng transaction với thay đổi dữ liệu. */
  void publish(DomainEvent event);
}
