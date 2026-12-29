package vt.voyager.notification_service.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.notification_service.domain.value.Person;

public record BellResult(List<Line> items, Long nextCursor) {
  public record Line(
      long id,
      String kind,
      Instant createdAt,
      boolean read,
      List<Person> people,
      int peopleCount,
      long position,
      UUID postId,
      UUID commentId,
      String contentKind,
      Instant contentAt,
      UUID placeId,
      String placeName) {}
}
