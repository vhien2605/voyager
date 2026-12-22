package vt.voyager.user_service.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.user_service.application.dto.SessionCheckQuery;
import vt.voyager.user_service.domain.exception.RevocationUnavailableException;
import vt.voyager.user_service.domain.port.TokenRevocationPort;
import vt.voyager.user_service.domain.value.UserId;

class SessionUseCaseTest {
  private final TokenRevocationPort down =
      new TokenRevocationPort() {
        @Override
        public boolean isRevoked(String sessionId, UserId userId, Instant issuedAt) {
          throw new RevocationUnavailableException(new IllegalStateException());
        }

        @Override
        public void revokeUser(UserId userId, Instant issuedBefore) {}

        @Override
        public void revokeSession(String sessionId) {
          throw new RevocationUnavailableException(new IllegalStateException());
        }
      };

  private final SessionUseCase useCase = new SessionUseCase(down);

  @Test
  void anUnreachableStoreOnlyBlocksSensitiveRequests() {
    assertThat(useCase.isRevoked(query(false))).isFalse();
    assertThatThrownBy(() -> useCase.isRevoked(query(true)))
        .isInstanceOf(RevocationUnavailableException.class);
    assertThatThrownBy(() -> useCase.logout("sid"))
        .isInstanceOf(RevocationUnavailableException.class);
  }

  private static SessionCheckQuery query(boolean sensitive) {
    return new SessionCheckQuery(UUID.randomUUID(), "sid", Instant.now(), sensitive);
  }
}
