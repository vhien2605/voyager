package vt.voyager.user_service.domain.value;

import java.time.Instant;

/** Một phiên đăng xuất ở identity provider; {@code sessionId} là claim sid của token. */
public record SessionLogout(String sessionId, Instant at) {}
