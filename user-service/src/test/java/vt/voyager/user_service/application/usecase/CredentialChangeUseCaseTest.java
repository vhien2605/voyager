package vt.voyager.user_service.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.user_service.domain.port.IdentityProviderPort;
import vt.voyager.user_service.domain.port.TokenRevocationPort;
import vt.voyager.user_service.domain.value.AccountEvent;
import vt.voyager.user_service.domain.value.CredentialChange;
import vt.voyager.user_service.domain.value.SessionLogout;
import vt.voyager.user_service.domain.value.UserId;

class CredentialChangeUseCaseTest {
  private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

  private final Map<UserId, Instant> revoked = new HashMap<>();
  private final TokenRevocationPort revocations =
      new TokenRevocationPort() {
        @Override
        public boolean isRevoked(String sessionId, UserId userId, Instant issuedAt) {
          return false;
        }

        @Override
        public void revokeSession(String sessionId) {}

        @Override
        public void revokeUser(UserId userId, Instant issuedBefore) {
          revoked.put(userId, issuedBefore);
        }
      };

  private void run(CredentialChange... changes) {
    IdentityProviderPort provider =
        new IdentityProviderPort() {
          @Override
          public List<CredentialChange> passwordChangesSince(Instant since) {
            assertThat(since).isEqualTo(NOW.minus(Duration.ofSeconds(330)));
            return List.of(changes);
          }

          @Override
          public List<AccountEvent> accountEventsSince(Instant since) {
            return List.of();
          }

          @Override
          public List<SessionLogout> logoutsSince(Instant since) {
            return List.of();
          }

          @Override
          public Optional<String> emailOf(UserId userId) {
            return Optional.empty();
          }
        };
    new CredentialChangeUseCase(provider, revocations, Clock.fixed(NOW, ZoneOffset.UTC))
        .revokeTokensIssuedBeforePasswordChanges();
  }

  @Test
  void revokesTokensIssuedBeforeTheLatestChangeOfEachUser() {
    var user = new UserId(UUID.randomUUID());

    run(
        new CredentialChange(user, NOW.minusSeconds(20)),
        new CredentialChange(user, NOW.minusSeconds(90)));

    assertThat(revoked).containsExactly(Map.entry(user, NOW.minusSeconds(20)));
  }

  /** Claim iat chỉ tới giây: token cấp ngay sau khi đổi, cùng giây đó, không được bị chặn. */
  @Test
  void keepsTheTokenIssuedInTheSameSecondAsTheChange() {
    var user = new UserId(UUID.randomUUID());

    run(new CredentialChange(user, NOW.minusSeconds(20).plusMillis(656)));

    assertThat(revoked).containsExactly(Map.entry(user, NOW.minusSeconds(20)));
  }

  @Test
  void ignoresChangesOlderThanAnyAccessTokenStillAlive() {
    run(new CredentialChange(new UserId(UUID.randomUUID()), NOW.minusSeconds(600)));

    assertThat(revoked).isEmpty();
  }
}
