package vt.voyager.user_service.domain.value;

import java.util.Objects;
import java.util.UUID;

/** Subject của Keycloak. */
public record UserId(UUID value) {
  public UserId {
    Objects.requireNonNull(value, "userId");
  }
}
