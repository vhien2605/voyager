package vt.voyager.community_service.application.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.domain.value.PostVisibility;

/** Nội dung của một bài như recommend-service cần để lập chỉ mục. */
public record PostSource(
    UUID id,
    long version,
    UUID authorId,
    Instant createdAt,
    PostVisibility visibility,
    boolean published,
    boolean broken,
    boolean shared,
    long people,
    Content live,
    Content draft) {

  public record Content(String text, Set<String> hashtags) {}
}
