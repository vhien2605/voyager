package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import java.util.UUID;

/** Trip Member; tên và ảnh có khi user-service trả lời (FR-016). */
public record MemberResponse(
    UUID userId, String role, String displayName, String username, String avatarUrl) {}
