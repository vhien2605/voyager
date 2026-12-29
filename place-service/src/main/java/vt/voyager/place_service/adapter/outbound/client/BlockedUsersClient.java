package vt.voyager.place_service.adapter.outbound.client;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.place_service.domain.port.BlockedUsersPort;
import vt.voyager.place_service.domain.value.UserId;

/**
 * Danh sách chặn từ Circle của user-service. Trong Redis giữ 24 giờ kèm giờ hỏi: mới trong 55 giây
 * thì dùng luôn, cũ hơn thì hỏi lại và chỉ dùng bản cũ khi hỏi không được.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BlockedUsersClient implements BlockedUsersPort {
  private static final Duration FRESH = Duration.ofSeconds(55);
  private static final Duration KEPT = Duration.ofHours(24);
  private static final Duration MAX_WAIT = Duration.ofMillis(500);
  private static final String KEY = "place:blocked:";

  private record Answer(List<UUID> blockedIds) {}

  private record Remembered(Set<UserId> ids, Instant at) {}

  private final RestClient userService;
  private final StringRedisTemplate redis;
  private final Clock clock;
  private final Semaphore calls = new Semaphore(16);

  @Override
  public Set<UserId> blockedWith(UserId viewer) {
    var known = remembered(viewer);
    var asked = clock.instant();
    if (known != null && Duration.between(known.at(), asked).compareTo(FRESH) < 0) {
      return known.ids();
    }
    var answer = ask(viewer);
    if (answer == null) {
      return known == null ? Set.of() : known.ids();
    }
    remember(viewer, asked, answer);
    return answer;
  }

  /** {@code null} khi không hỏi được. */
  private Set<UserId> ask(UserId viewer) {
    try {
      if (!calls.tryAcquire(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        return null;
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    }
    try {
      var answer =
          userService
              .get()
              .uri("http://user-service/internal/social/users/{user}/circle", viewer.value())
              .retrieve()
              .body(Answer.class);
      // Thiếu danh sách thì không coi là "không chặn ai".
      return answer == null || answer.blockedIds() == null
          ? null
          : answer.blockedIds().stream().map(UserId::new).collect(Collectors.toUnmodifiableSet());
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của user-service.
      log.debug("Chưa lấy được danh sách chặn: {}", e.getClass().getSimpleName());
      return null;
    } finally {
      calls.release();
    }
  }

  private Remembered remembered(UserId viewer) {
    try {
      String value = redis.opsForValue().get(key(viewer));
      if (value == null) {
        return null;
      }
      var parts = value.split("\\|", 2);
      var ids =
          Arrays.stream(parts[1].split(","))
              .filter(it -> !it.isEmpty())
              .map(it -> new UserId(UUID.fromString(it)))
              .collect(Collectors.toUnmodifiableSet());
      return new Remembered(ids, Instant.ofEpochMilli(Long.parseLong(parts[0])));
    } catch (DataAccessException e) {
      log.debug("Không đọc được cache danh sách chặn");
      return null;
    }
  }

  private void remember(UserId viewer, Instant at, Set<UserId> ids) {
    var value =
        at.toEpochMilli()
            + "|"
            + ids.stream().map(it -> it.value().toString()).collect(Collectors.joining(","));
    try {
      redis.opsForValue().set(key(viewer), value, KEPT);
    } catch (DataAccessException e) {
      log.debug("Không ghi được cache danh sách chặn");
    }
  }

  private static String key(UserId viewer) {
    return KEY + viewer.value();
  }
}
