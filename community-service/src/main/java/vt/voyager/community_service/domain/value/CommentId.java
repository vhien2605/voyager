package vt.voyager.community_service.domain.value;

import java.util.Objects;
import java.util.UUID;

public record CommentId(UUID value) {
  public CommentId {
    Objects.requireNonNull(value);
  }
}
