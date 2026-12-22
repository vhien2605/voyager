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
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import vt.voyager.user_service.adapter.configuration.KeycloakProperties;
import vt.voyager.user_service.domain.port.IdentityProviderPort;
import vt.voyager.user_service.domain.value.AccountEvent;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.CredentialChange;
import vt.voyager.user_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class KeycloakEventsAdapter implements IdentityProviderPort {

  private record Token(String access_token) {}

  private record Event(long time, String type, String userId, Map<String, String> details) {}

  private static final int PAGE = 500;

  private final KeycloakProperties keycloak;
  private final RestClient http = RestClient.create();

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
    if (keycloak.clientSecret() == null || keycloak.clientSecret().isBlank()) {
      return List.of();
    }
    String token = accessToken();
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
              .header("Authorization", "Bearer " + token)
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

  private String accessToken() {
    var form = new LinkedMultiValueMap<String, String>();
    form.add("grant_type", "client_credentials");
    form.add("client_id", keycloak.clientId());
    form.add("client_secret", keycloak.clientSecret());
    return http.post()
        .uri(
            keycloak.baseUrl() + "/realms/{realm}/protocol/openid-connect/token", keycloak.realm())
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .body(form)
        .retrieve()
        .body(Token.class)
        .access_token();
  }
}
