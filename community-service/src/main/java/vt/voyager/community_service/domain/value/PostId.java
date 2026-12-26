package vt.voyager.community_service.domain.value;

import java.util.Objects;
import java.util.UUID;

public record PostId(UUID value) {
  public PostId {
    Objects.requireNonNull(value);
  }
}
