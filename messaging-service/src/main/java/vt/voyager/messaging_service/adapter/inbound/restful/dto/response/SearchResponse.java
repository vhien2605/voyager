package vt.voyager.messaging_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SearchResponse(
    List<FoundResponse> conversations,
    List<HitResponse> messages,
    List<MessagePageResponse.PersonResponse> people,
    String nextCursor,
    boolean messagesUnavailable) {

  public record FoundResponse(
      UUID id,
      String kind,
      String name,
      MessagePageResponse.PersonResponse peer,
      List<UUID> faces) {}

  public record HitResponse(
      FoundResponse conversation, long seq, UUID senderId, Instant sentAt, String snippet) {}
}
