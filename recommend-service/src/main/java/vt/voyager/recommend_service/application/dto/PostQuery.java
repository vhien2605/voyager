package vt.voyager.recommend_service.application.dto;

import java.util.List;
import java.util.UUID;

public record PostQuery(
    List<String> words,
    UUID viewerId,
    List<UUID> friendIds,
    List<UUID> excludedAuthorIds,
    PostHit after,
    int size) {

  /** Từ khoá không được vào log. */
  @Override
  public String toString() {
    return "PostQuery";
  }
}
