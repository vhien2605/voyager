package vt.voyager.user_service.domain.repository;

import java.util.UUID;

public interface InboxRepository {
  /** false nếu event đã được xử lý trước đó. */
  boolean markReceived(UUID eventId);
}
