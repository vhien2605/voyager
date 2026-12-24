package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

public record ConversationResponse(
    UUID id,
    String kind,
    String name,
    long version,
    long lastSeq,
    boolean canSend,
    boolean blockedByMe,
    boolean muted,
    List<MemberResponse> members) {

  public record MemberResponse(
      UUID userId,
      String username,
      String displayName,
      AvatarResponse avatar,
      String role,
      long deliveredSeq,
      long readSeq) {}

  public record AvatarResponse(String url512, String url128) {}
}
