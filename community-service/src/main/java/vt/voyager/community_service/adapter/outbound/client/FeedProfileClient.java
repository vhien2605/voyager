package vt.voyager.community_service.adapter.outbound.client;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.community_service.application.dto.FeedProfile;
import vt.voyager.community_service.application.port.outbound.FeedProfilePort;
import vt.voyager.community_service.domain.value.UserId;

/** Sở thích và công tắc từ user-service; không nhớ lại, để tắt là có tác dụng ngay (ADR-009). */
@Slf4j
@Component
@RequiredArgsConstructor
public class FeedProfileClient implements FeedProfilePort {
  private final RestClient feedServices;

  @Override
  public Optional<FeedProfile> of(UserId user) {
    try {
      var answer =
          feedServices
              .get()
              .uri("http://user-service/internal/users/{user}/feed-profile", user.value())
              .retrieve()
              .body(FeedProfile.class);
      return answer == null || answer.interests() == null || answer.styles() == null
          ? Optional.empty()
          : Optional.of(answer);
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của user-service.
      log.debug("Chưa lấy được sở thích: {}", e.getClass().getSimpleName());
      return Optional.empty();
    }
  }
}
