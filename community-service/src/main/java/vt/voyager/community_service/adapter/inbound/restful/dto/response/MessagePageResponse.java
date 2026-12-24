package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

public record MessagePageResponse(
    List<MessageResponse> items, List<PersonResponse> people, long lastSeq, int unreadCount) {

  public record PersonResponse(
      UUID userId,
      String username,
      String displayName,
      ConversationResponse.AvatarResponse avatar) {}
}
