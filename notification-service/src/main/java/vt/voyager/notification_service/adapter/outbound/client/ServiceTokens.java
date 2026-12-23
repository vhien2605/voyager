package vt.voyager.notification_service.adapter.outbound.client;

import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import vt.voyager.notification_service.adapter.configuration.KeycloakProperties;

/** Token client credentials để gọi API nội bộ, dùng lại tới gần lúc hết hạn. */
@Component
@RequiredArgsConstructor
public class ServiceTokens {
  private static final long EARLY_SECONDS = 30;

  private record Token(String access_token, long expires_in) {}

  private final KeycloakProperties keycloak;
  private final RestClient plainHttp;
  private final Clock clock;
  private String current;
  private Instant goodUntil = Instant.MIN;

  public synchronized String accessToken() {
    if (clock.instant().isBefore(goodUntil)) {
      return current;
    }
    var form = new LinkedMultiValueMap<String, String>();
    form.add("grant_type", "client_credentials");
    form.add("client_id", keycloak.clientId());
    form.add("client_secret", keycloak.clientSecret());
    var token =
        plainHttp
            .post()
            .uri(
                keycloak.baseUrl() + "/realms/{realm}/protocol/openid-connect/token",
                keycloak.realm())
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(Token.class);
    current = token.access_token();
    goodUntil = clock.instant().plusSeconds(token.expires_in() - EARLY_SECONDS);
    return current;
  }
}
