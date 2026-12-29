package vt.voyager.place_service.domain.value;

import java.util.Objects;
import java.util.UUID;

public record ReviewId(UUID value) {
  public ReviewId {
    Objects.requireNonNull(value);
  }
}
