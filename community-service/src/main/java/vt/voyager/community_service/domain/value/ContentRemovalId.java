package vt.voyager.community_service.domain.value;

import java.util.Objects;
import java.util.UUID;

public record ContentRemovalId(UUID value) {
  public ContentRemovalId {
    Objects.requireNonNull(value);
  }
}
