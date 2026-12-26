package vt.voyager.messaging_service.domain.value;

import java.time.Instant;
import java.util.UUID;

/** Tin cuối của trang trước. */
public record SearchCursor(Instant sentAt, UUID conversationId, long seq) {}
