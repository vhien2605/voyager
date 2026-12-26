package vt.voyager.recommend_service.application.dto;

import java.time.Instant;

/** {@code afterId} null ở trang đầu. */
public record ChangesCursor(Instant since, String afterId) {}
