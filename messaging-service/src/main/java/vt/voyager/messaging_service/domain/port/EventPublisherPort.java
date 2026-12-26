package vt.voyager.messaging_service.domain.port;

import vt.voyager.messaging_service.domain.event.DomainEvent;

public interface EventPublisherPort {
  /** Ghi vào outbox trong cùng giao dịch với thay đổi dữ liệu. */
  void publish(DomainEvent event);
}
