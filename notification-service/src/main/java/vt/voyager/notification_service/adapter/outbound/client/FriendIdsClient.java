package vt.voyager.notification_service.adapter.outbound.client;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.notification_service.domain.exception.DirectoryUnavailableException;
import vt.voyager.notification_service.domain.port.FriendsPort;
import vt.voyager.notification_service.domain.value.UserId;

/**
 * Danh sách bạn từ API nội bộ, cache Redis 10 phút. Khoá gồm số đời chung và số thế hệ của người đó,
 * cả hai đọc trước khi gọi API: câu trả lời về muộn chỉ ghi được vào khoá không còn ai đọc.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FriendIdsClient implements FriendsPort {
  private static final Duration TTL = Duration.ofMinutes(10);
  private static final Duration MAX_WAIT = Duration.ofSeconds(2);
  private static final Duration KEEP_GENERATION = Duration.ofDays(1);
  private static final String EPOCH = "friends:epoch";
  private static final String GENERATION = "friends:gen:";

  private final RestClient userService;
  private final StringRedisTemplate redis;

  /** Không để 1000 người nối lại cùng lúc dồn hết sang user-service. */
  private final Semaphore calls = new Semaphore(8);

  /** Số lần không xoá được cache; bắt đầu từ 1 để đổi đời ngay lần dùng đầu sau khi khởi động. */
  private final AtomicLong failures = new AtomicLong(1);

  private volatile long cleared;

  @Override
  public Set<UserId> friendsOf(UserId user) {
    String key = null;
    try {
      key = key(user);
      String cached = redis.opsForValue().get(key);
      if (cached != null) {
        return Arrays.stream(cached.split(","))
            .filter(it -> !it.isEmpty())
            .map(it -> new UserId(UUID.fromString(it)))
            .collect(Collectors.toSet());
      }
    } catch (DataAccessException e) {
      key = null;
    }
    List<UUID> ids = ask(user);
    if (key != null) {
      try {
        redis
            .opsForValue()
            .set(key, ids.stream().map(UUID::toString).collect(Collectors.joining(",")), TTL);
      } catch (DataAccessException e) {
        log.debug("Không ghi được cache bạn bè: {}", e.getMessage());
      }
    }
    return ids.stream().map(UserId::new).collect(Collectors.toSet());
  }

  @Override
  public void forget(UserId one, UserId other) {
    try {
      for (var user : List.of(one, other)) {
        redis.opsForValue().increment(GENERATION + user.value());
        redis.expire(GENERATION + user.value(), KEEP_GENERATION);
      }
    } catch (DataAccessException e) {
      failures.incrementAndGet();
      log.warn("Không xoá được cache bạn bè, sẽ bỏ toàn bộ cache: {}", e.getMessage());
    }
  }

  private String key(UserId user) {
    if (cleared != failures.get()) {
      newEpoch();
    }
    var parts = redis.opsForValue().multiGet(List.of(EPOCH, GENERATION + user.value()));
    return "friends:%s:%s:%s"
        .formatted(
            parts.get(0) == null ? "0" : parts.get(0),
            parts.get(1) == null ? "0" : parts.get(1),
            user.value());
  }

  private synchronized void newEpoch() {
    long seen = failures.get();
    if (cleared != seen) {
      redis.opsForValue().increment(EPOCH);
      cleared = seen;
    }
  }

  private List<UUID> ask(UserId user) {
    try {
      if (!calls.tryAcquire(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        throw new DirectoryUnavailableException(new TimeoutException("Quá nhiều lời gọi đang chờ"));
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DirectoryUnavailableException(e);
    }
    try {
      return userService
          .get()
          .uri("http://user-service/internal/social/users/{id}/friend-ids", user.value())
          .retrieve()
          .body(new ParameterizedTypeReference<List<UUID>>() {});
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của user-service.
      throw new DirectoryUnavailableException(e);
    } finally {
      calls.release();
    }
  }
}
