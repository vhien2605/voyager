package vt.voyager.community_service.domain.value;

import java.util.Objects;
import java.util.UUID;

public record AttachmentId(UUID value) {
  public AttachmentId {
    Objects.requireNonNull(value);
  }
}
