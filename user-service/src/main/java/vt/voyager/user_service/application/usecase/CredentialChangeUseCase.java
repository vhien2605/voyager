package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.port.inbound.CredentialChangePort;
import vt.voyager.user_service.domain.port.IdentityProviderPort;
import vt.voyager.user_service.domain.port.TokenRevocationPort;

/** Đổi mật khẩu và đăng xuất làm trên trang Keycloak, nên user-service tự đọc sự kiện để thu hồi. */
@RequiredArgsConstructor
public class CredentialChangeUseCase implements CredentialChangePort {
  /** Quá khoảng này thì mọi access token cấp trước sự kiện đã hết hạn. */
  private static final Duration WINDOW = Duration.ofSeconds(330);

  private final IdentityProviderPort identityProvider;
  private final TokenRevocationPort revocations;
  private final Clock clock;

  @Override
  public void revokeTokensIssuedBeforePasswordChanges() {
    Instant since = clock.instant().minus(WINDOW);
    identityProvider.passwordChangesSince(since).stream()
        .filter(change -> change.at().isAfter(since))
        .sorted((a, b) -> a.at().compareTo(b.at()))
        // Claim iat chỉ tới giây; giữ mili giây thì chặn cả token cấp ngay sau khi đổi.
        .forEach(
            change ->
                revocations.revokeUser(
                    change.userId(), change.at().truncatedTo(ChronoUnit.SECONDS)));
  }

  /** Chỉ chặn đúng phiên đó; đọc lại cùng sự kiện thì ghi lại cùng khoá. */
  @Override
  public void revokeSessionsLoggedOut() {
    Instant since = clock.instant().minus(WINDOW);
    identityProvider.logoutsSince(since).stream()
        .filter(logout -> logout.at().isAfter(since))
        .forEach(logout -> revocations.revokeSession(logout.sessionId()));
  }
}
