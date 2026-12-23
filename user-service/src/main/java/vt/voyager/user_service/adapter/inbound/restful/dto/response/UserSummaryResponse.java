package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.UUID;

public record UserSummaryResponse(
    UUID userId, String username, String displayName, PublicAvatarResponse avatar) {}
