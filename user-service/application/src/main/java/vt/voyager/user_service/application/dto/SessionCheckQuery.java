package vt.voyager.user_service.application.dto;

import java.time.Instant;
import java.util.UUID;

/** sensitive: thao tác phải từ chối khi không kiểm tra được thu hồi. */
public record SessionCheckQuery(
    UUID userId, String sessionId, Instant issuedAt, boolean sensitive) {}
