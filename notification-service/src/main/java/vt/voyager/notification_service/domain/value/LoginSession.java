package vt.voyager.notification_service.domain.value;

import java.time.Instant;

/** Phiên của token đã xin vé; {@code sessionId} trống nếu token không có sid. */
public record LoginSession(UserId userId, String sessionId, Instant issuedAt) {}
