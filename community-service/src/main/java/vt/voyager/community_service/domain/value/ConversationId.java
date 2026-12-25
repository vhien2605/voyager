package vt.voyager.community_service.domain.value;

import java.util.Objects;
import java.util.UUID;

public record ConversationId(UUID value) {
  public ConversationId {
    Objects.requireNonNull(value);
  }
}
