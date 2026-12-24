package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.UUID;

public record MessageableResponse(UUID userId, boolean allowed, boolean blockedByMe) {}
