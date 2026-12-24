package vt.voyager.user_service.adapter.outbound.client;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.user_service.adapter.configuration.KeycloakProperties;
import vt.voyager.user_service.domain.exception.IdentityProviderUnavailableException;
import vt.voyager.user_service.domain.port.IdentityProviderPort;
import vt.voyager.user_service.domain.value.AccountEvent;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.CredentialChange;
import vt.voyager.user_service.domain.value.SessionLogout;
import vt.voyager.user_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class KeycloakEventsAdapter implements IdentityProviderPort {

  private record Event(
      long time, String type, String userId, String sessionId, Map<String, String> details) {}

  private record User(String email) {}

  private static final int PAGE = 500;

  private final KeycloakProperties keycloak;
  private final RestClient http;

  @Override
  public List<CredentialChange> passwordChangesSince(Instant since) {
    return events("UPDATE_CREDENTIAL&type=UPDATE_PASSWORD&type=RESET_PASSWORD", since).stream()
        .filter(KeycloakEventsAdapter::changedThePassword)
        .map(
            event ->
                new CredentialChange(
                    new UserId(UUID.fromString(event.userId())),
                    Instant.ofEpochMilli(event.time())))
        .toList();
  }

  @Override
  public List<AccountEvent> accountEventsSince(Instant since) {
    String types =
        "LOGIN&type=LOGOUT&type=UPDATE_CREDENTIAL&type=UPDATE_PASSWORD&type=RESET_PASSWORD";
    return events(types, since).stream()
        .filter(event -> event.userId() != null)
        .flatMap(event -> toAccountEvent(event).stream())
        .toList();
  }

  @Override
  public List<SessionLogout> logoutsSince(Instant since) {
    return events("LOGOUT", since).stream()
        .filter(event -> "LOGOUT".equals(event.type()) && event.sessionId() != null)
        .map(event -> new SessionLogout(event.sessionId(), Instant.ofEpochMilli(event.time())))
        .toList();
  }

  @Override
  public Optional<String> emailOf(UserId userId) {
    if (!configured()) {
      throw new IdentityProviderUnavailableException(null);
    }
    try {
      User user =
          http.get()
              .uri(
                  keycloak.baseUrl() + "/admin/realms/{realm}/users/{userId}",
                  keycloak.realm(),
                  userId.value())
              .retrieve()
              .body(User.class);
      return Optional.ofNullable(user.email());
    } catch (HttpClientErrorException.NotFound e) {
      return Optional.empty();
    } catch (RestClientException | OAuth2AuthorizationException e) {
      throw new IdentityProviderUnavailableException(e);
    }
  }

  private boolean configured() {
    return keycloak.clientSecret() != null && !keycloak.clientSecret().isBlank();
  }

  private static Optional<AccountEvent> toAccountEvent(Event event) {
    ActivityType type =
        switch (event.type()) {
          case "LOGIN" -> ActivityType.LOGIN;
          case "LOGOUT" -> ActivityType.LOGOUT;
          case "RESET_PASSWORD" -> ActivityType.PASSWORD_RESET;
          case "UPDATE_PASSWORD", "UPDATE_CREDENTIAL" ->
              changedThePassword(event) ? ActivityType.PASSWORD_CHANGED : null;
          default -> null;
        };
    // Keycloak phát hai sự kiện cùng thời điểm cho một lần đổi mật khẩu; khoá này gộp chúng lại.
    return Optional.ofNullable(type)
        .map(
            it ->
                new AccountEvent(
                    "kc:" + event.userId() + ":" + it + ":" + event.time(),
                    new UserId(UUID.fromString(event.userId())),
                    it,
                    Instant.ofEpochMilli(event.time())));
  }

  /** Đọc hết các trang: Keycloak không trả quá {@code max} dòng một lần. */
  private List<Event> events(String types, Instant since) {
    if (!configured()) {
      return List.of();
    }
    List<Event> all = new ArrayList<>();
    List<Event> batch;
    do {
      batch =
          http.get()
              .uri(
                  keycloak.baseUrl()
                      + "/admin/realms/{realm}/events?type="
                      + types
                      + "&first={first}&max={max}&dateFrom={from}",
                  keycloak.realm(),
                  all.size(),
                  PAGE,
                  since.atZone(ZoneOffset.UTC).toLocalDate().minusDays(1))
              .retrieve()
              .body(new ParameterizedTypeReference<List<Event>>() {});
      all.addAll(batch);
    } while (batch.size() == PAGE);
    return all;
  }

  private static boolean changedThePassword(Event event) {
    return event.userId() != null
        && (!"UPDATE_CREDENTIAL".equals(event.type())
            || (event.details() != null
                && "password".equals(event.details().get("credential_type"))));
  }
}
