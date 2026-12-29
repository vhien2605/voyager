package vt.voyager.place_service.domain.value;

import java.util.Objects;
import java.util.UUID;

public record PhotoId(UUID value) {
  public PhotoId {
    Objects.requireNonNull(value);
  }
}
