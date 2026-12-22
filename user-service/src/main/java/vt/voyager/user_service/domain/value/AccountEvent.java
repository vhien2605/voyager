package vt.voyager.user_service.domain.value;

import java.time.Instant;

/** Việc xảy ra ở identity provider; {@code sourceKey} giống nhau thì là cùng một việc. */
public record AccountEvent(String sourceKey, UserId userId, ActivityType type, Instant at) {}
