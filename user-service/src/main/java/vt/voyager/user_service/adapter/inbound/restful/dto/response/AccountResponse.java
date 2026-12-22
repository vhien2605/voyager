package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.UUID;

public record AccountResponse(
    UUID userId, String email, String displayName, String roleLevel, boolean locked) {}
