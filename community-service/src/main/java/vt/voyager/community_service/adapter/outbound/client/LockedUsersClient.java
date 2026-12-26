package vt.voyager.community_service.adapter.outbound.client;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.community_service.domain.exception.DependencyUnavailableException;
import vt.voyager.community_service.domain.port.LockedUsersPort;
import vt.voyager.community_service.domain.value.UserId;

/** Tài khoản bị khoá từ user-service, nhớ trong bộ nhớ 60 giây: một danh sách chung cho mọi người. */
@Component
@RequiredArgsConstructor
public class LockedUsersClient implements LockedUsersPort {
  private static final Duration TTL = Duration.ofSeconds(60);
  private static final Duration MAX_WAIT = Duration.ofMillis(500);

  private record Answer(List<UUID> ids) {}

  private record Remembered(Set<UserId> ids, Instant at) {}

  private final RestClient userService;
  private final Clock clock;

  /** Một người hỏi, những người khác chờ ngắn rồi dùng câu trả lời đó. */
  private final ReentrantLock turn = new ReentrantLock();

  private volatile Remembered remembered;

  @Override
  public Set<UserId> locked() {
    var known = fresh();
    if (known != null) {
      return known;
    }
    try {
      if (!turn.tryLock(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        throw new DependencyUnavailableException(new TimeoutException("Quá nhiều lời gọi đang chờ"));
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DependencyUnavailableException(e);
    }
    try {
      known = fresh();
      return known != null ? known : ask();
    } finally {
      turn.unlock();
    }
  }

  private Set<UserId> fresh() {
    var it = remembered;
    return it != null && Duration.between(it.at(), clock.instant()).abs().compareTo(TTL) < 0
        ? it.ids()
        : null;
  }

  private Set<UserId> ask() {
    var asked = clock.instant();
    try {
      var answer =
          userService
              .get()
              .uri("http://user-service/internal/users/locked")
              .retrieve()
              .body(Answer.class);
      // Coi câu trả lời thiếu là "không ai bị khoá" thì tài khoản bị khoá lại được đếm.
      if (answer == null || answer.ids() == null) {
        throw new DependencyUnavailableException(new IllegalStateException("Câu trả lời rỗng"));
      }
      var ids = answer.ids().stream().map(UserId::new).collect(Collectors.toUnmodifiableSet());
      remembered = new Remembered(ids, asked);
      return ids;
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của user-service.
      throw new DependencyUnavailableException(e);
    }
  }
}
