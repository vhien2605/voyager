package vt.voyager.user_service.adapter.outbound.client;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import vt.voyager.user_service.adapter.configuration.KeycloakProperties;
import vt.voyager.user_service.domain.port.IdentityProviderPort;
import vt.voyager.user_service.domain.value.CredentialChange;
import vt.voyager.user_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class KeycloakEventsAdapter implements IdentityProviderPort {

  private record Token(String access_token) {}

  private record Event(long time, String type, String userId, Map<String, String> details) {}

  private final KeycloakProperties keycloak;
  private final RestClient http = RestClient.create();

  @Override
  public List<CredentialChange> passwordChangesSince(Instant since) {
    if (keycloak.clientSecret() == null || keycloak.clientSecret().isBlank()) {
      return List.of();
    }
    List<Event> events =
        http.get()
            .uri(
                keycloak.baseUrl()
                    + "/admin/realms/{realm}/events?type=UPDATE_CREDENTIAL&type=UPDATE_PASSWORD"
                    + "&type=RESET_PASSWORD&max=1000&dateFrom={from}",
                keycloak.realm(),
                since.atZone(ZoneOffset.UTC).toLocalDate().minusDays(1))
            .header("Authorization", "Bearer " + accessToken())
            .retrieve()
            .body(new ParameterizedTypeReference<List<Event>>() {});
    return events.stream()
        .filter(KeycloakEventsAdapter::changedThePassword)
        .map(
            event ->
                new CredentialChange(
                    new UserId(UUID.fromString(event.userId())),
                    Instant.ofEpochMilli(event.time())))
        .toList();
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
