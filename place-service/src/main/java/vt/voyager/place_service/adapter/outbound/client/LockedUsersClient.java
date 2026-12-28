package vt.voyager.place_service.adapter.outbound.client;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.place_service.domain.exception.AccountDirectoryUnavailableException;
import vt.voyager.place_service.domain.port.LockedUsersPort;
import vt.voyager.place_service.domain.value.UserId;

/** Tài khoản bị khoá từ user-service; không nhớ, vì mỗi event phải thấy trạng thái hiện tại. */
@Component
@RequiredArgsConstructor
public class LockedUsersClient implements LockedUsersPort {
  private record Answer(List<UUID> ids) {}

  private final RestClient userService;

  @Override
  public Set<UserId> locked() {
    try {
      var answer =
          userService
              .get()
              .uri("http://user-service/internal/users/locked")
              .retrieve()
              .body(Answer.class);
      // Coi câu trả lời thiếu là "không ai bị khoá" thì mọi người đang bị khoá được mở.
      if (answer == null || answer.ids() == null) {
        throw new AccountDirectoryUnavailableException(
            new IllegalStateException("Câu trả lời rỗng"));
      }
      return answer.ids().stream().map(UserId::new).collect(Collectors.toUnmodifiableSet());
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của user-service.
      throw new AccountDirectoryUnavailableException(e);
    }
  }
}
