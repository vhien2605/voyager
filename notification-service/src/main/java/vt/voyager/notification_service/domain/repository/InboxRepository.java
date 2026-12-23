package vt.voyager.notification_service.domain.repository;

import java.util.UUID;

public interface InboxRepository {
  /** Trả false nếu event này đã xử lý. */
  boolean markReceived(UUID eventId);
}
