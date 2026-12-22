package vt.voyager.user_service.domain.value;

import java.time.Instant;

public record Activity(ActivityType type, Instant occurredAt) {}
