package vt.voyager.messaging_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ConversationPageResponse(
    List<SummaryResponse> items,
    List<MessagePageResponse.PersonResponse> people,
    String nextCursor) {

  public record SummaryResponse(
      UUID id,
      String kind,
      String name,
      MessagePageResponse.PersonResponse peer,
      LastMessageResponse lastMessage,
      boolean unread,
      boolean muted,
      List<UUID> faces) {}

  public record LastMessageResponse(
      long seq,
      UUID senderId,
      String kind,
      String text,
      Instant sentAt,
      boolean recalled,
      String attachment,
      int attachments,
      SystemResponse system) {}
}
