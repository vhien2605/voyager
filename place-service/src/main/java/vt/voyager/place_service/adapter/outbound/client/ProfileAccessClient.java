package vt.voyager.place_service.adapter.outbound.client;

import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.place_service.domain.exception.ProfileAccessUnavailableException;
import vt.voyager.place_service.domain.port.ProfileAccessPort;
import vt.voyager.place_service.domain.value.UserId;

/** Luật Profile visibility nằm ở user-service; không nhớ, hỏi không được thì từ chối (ADR-006). */
@Component
@RequiredArgsConstructor
public class ProfileAccessClient implements ProfileAccessPort {
  private record Answer(Boolean visible) {}

  private final RestClient userService;

  @Override
  public boolean visible(UserId viewer, UserId owner) {
    try {
      var answer =
          userService
              .get()
              .uri(
                  "http://user-service/internal/social/users/{viewer}/profiles/{owner}/access",
                  viewer.value(),
                  owner.value())
              .retrieve()
              .body(Answer.class);
      if (answer == null || answer.visible() == null) {
        throw new ProfileAccessUnavailableException(new IllegalStateException("Câu trả lời rỗng"));
      }
      return answer.visible();
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của user-service.
      throw new ProfileAccessUnavailableException(e);
    }
  }
}
