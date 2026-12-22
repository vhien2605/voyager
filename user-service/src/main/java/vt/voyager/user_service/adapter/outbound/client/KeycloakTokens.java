package vt.voyager.user_service.adapter.outbound.client;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import vt.voyager.user_service.adapter.configuration.KeycloakProperties;

/** Token client credentials của service account user-service. */
@Component
@RequiredArgsConstructor
public class KeycloakTokens {

  private record Token(String access_token) {}

  private final KeycloakProperties keycloak;
  private final RestClient http = RestClient.create();

  public String accessToken() {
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
