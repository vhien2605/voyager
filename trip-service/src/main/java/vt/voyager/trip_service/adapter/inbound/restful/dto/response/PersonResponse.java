package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import java.util.UUID;

/** {@code Person}: một bạn có thể mời; tên và ảnh có khi user-service trả lời. */
public record PersonResponse(UUID userId, String displayName, String username, String avatarUrl) {}
