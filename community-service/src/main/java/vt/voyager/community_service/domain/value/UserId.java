package vt.voyager.community_service.domain.value;

import java.util.Objects;
import java.util.UUID;

public record UserId(UUID value) {
  public UserId {
    Objects.requireNonNull(value);
  }
}
