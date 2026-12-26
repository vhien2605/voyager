package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.UUID;

public record PersonResponse(
    UUID userId, String username, String displayName, AvatarResponse avatar) {

  public record AvatarResponse(String url512, String url128) {}
}
