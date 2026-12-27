package vt.voyager.trip_service.adapter.outbound.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.trip_service.domain.exception.DependencyUnavailableException;
import vt.voyager.trip_service.domain.port.SocialGraph;
import vt.voyager.trip_service.domain.value.Circle;

/**
 * {@code GET /internal/social/users/{id}/circle} của user-service, bằng token client credentials
 * (ADR-034). Mọi lỗi, kể cả không xin được token, là 503.
 */
public class HttpSocialGraph implements SocialGraph {
  @JsonIgnoreProperties(ignoreUnknown = true)
  record CircleBody(List<UUID> friendIds, List<UUID> blockedIds) {}

  private final RestClient http;
  private final String baseUrl;

  public HttpSocialGraph(RestClient http, String baseUrl) {
    this.http = http;
    this.baseUrl = baseUrl;
  }

  @Override
  public Circle circle(UUID user) {
    try {
      var body =
          http.get()
              .uri(baseUrl + "/internal/social/users/{id}/circle", user)
              .retrieve()
              .body(CircleBody.class);
      if (body == null) {
        throw new IllegalStateException("circle rỗng");
      }
      return new Circle(
          body.friendIds() == null ? java.util.Set.of() : java.util.Set.copyOf(body.friendIds()),
          body.blockedIds() == null ? java.util.Set.of() : java.util.Set.copyOf(body.blockedIds()));
    } catch (RestClientException
        | OAuth2AuthorizationException
        | IllegalStateException e) {
      throw new DependencyUnavailableException("user-service", e);
    }
  }
}
