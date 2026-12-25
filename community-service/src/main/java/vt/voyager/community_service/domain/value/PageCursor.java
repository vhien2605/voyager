package vt.voyager.community_service.domain.value;

import java.time.Instant;
import java.util.UUID;

/** Vị trí trong danh sách: giờ tin cuối và id của cuộc trò chuyện cuối trang trước. */
public record PageCursor(Instant lastMessageAt, UUID conversationId) {}
