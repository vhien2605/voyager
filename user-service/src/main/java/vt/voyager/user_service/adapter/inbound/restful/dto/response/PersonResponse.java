package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.UUID;

/** Một dòng trong danh sách người dùng. */
public record PersonResponse(
    UUID userId,
    String username,
    String displayName,
    PublicAvatarResponse avatar,
    String relationship) {}
