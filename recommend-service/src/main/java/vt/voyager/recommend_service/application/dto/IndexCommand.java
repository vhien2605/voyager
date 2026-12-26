package vt.voyager.recommend_service.application.dto;

import java.util.UUID;

/** Một lệnh của Saga; {@code retried}: đã hỏng ít nhất một lần. */
public record IndexCommand(UUID postId, long version, boolean retried) {}
