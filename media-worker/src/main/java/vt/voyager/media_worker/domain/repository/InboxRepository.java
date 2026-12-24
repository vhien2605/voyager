package vt.voyager.media_worker.domain.repository;

import java.util.UUID;

public interface InboxRepository {
  /** false nếu event đã được xử lý trước đó. */
  boolean markReceived(UUID eventId);

  boolean isReceived(UUID eventId);
}
