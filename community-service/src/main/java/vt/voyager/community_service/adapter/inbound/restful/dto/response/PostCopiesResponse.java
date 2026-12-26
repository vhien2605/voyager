package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PostCopiesResponse(List<Copy> items) {
  public record Copy(
      UUID id,
      long version,
      UUID authorId,
      Instant createdAt,
      String visibility,
      boolean published,
      boolean broken,
      boolean shared,
      long people,
      Content live,
      Content draft) {}

  public record Content(String text, List<String> hashtags) {}
}
