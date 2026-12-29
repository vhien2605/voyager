package vt.voyager.notification_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code people} có tối đa 3 người gần nhất, {@code peopleCount} là tổng số người. */
public record BellResponse(List<Line> items, Long nextCursor) {
  public record Line(
      long id,
      String kind,
      Instant createdAt,
      boolean read,
      List<PersonResponse> people,
      int peopleCount,
      long position,
      UUID postId,
      UUID commentId,
      String contentKind,
      Instant contentAt,
      UUID placeId,
      String placeName,
      /* Chỉ tin đẩy mới có. */
      @JsonInclude(JsonInclude.Include.NON_NULL) Boolean merged) {}

  public record PersonResponse(
      UUID userId, String username, String displayName, AvatarResponse avatar) {}

  public record AvatarResponse(String url512, String url128) {}
}
