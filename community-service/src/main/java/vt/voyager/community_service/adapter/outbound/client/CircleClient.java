package vt.voyager.community_service.adapter.outbound.client;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.community_service.domain.exception.DependencyUnavailableException;
import vt.voyager.community_service.domain.port.CirclePort;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Circle từ user-service, nhớ 55 giây (cộng thời gian gọi vẫn dưới 60). Lưu dạng nhị phân: 1.500
 * người khoảng 24 KB. Redis ngừng thì hỏi thẳng; hỏi không được thì không nhớ gì.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CircleClient implements CirclePort {
  private static final Duration TTL = Duration.ofSeconds(55);
  private static final Duration MAX_WAIT = Duration.ofSeconds(1);
  private static final String KEY = "community:circle:";

  private record Answer(List<UUID> friendIds, List<UUID> followingIds, List<UUID> blockedIds) {}

  private final RestClient userService;
  private final RedisTemplate<String, byte[]> binaryRedis;

  /** Riêng cho Circle, rộng hơn các lời gọi khác: thiếu nó thì không đọc được bài nào. */
  private final Semaphore calls = new Semaphore(32);

  @Override
  public Circle of(UserId user) {
    var remembered = remembered(user);
    if (remembered != null) {
      return remembered;
    }
    var circle = ask(user);
    remember(user, circle);
    return circle;
  }

  /** Lỗi Redis để nguyên cho listener thử lại. */
  @Override
  public void forget(UserId user) {
    binaryRedis.delete(key(user));
  }

  private Circle ask(UserId user) {
    try {
      if (!calls.tryAcquire(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        throw new DependencyUnavailableException(new TimeoutException("Quá nhiều lời gọi đang chờ"));
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DependencyUnavailableException(e);
    }
    try {
      var answer =
          userService
              .get()
              .uri("http://user-service/internal/social/users/{user}/circle", user.value())
              .retrieve()
              .body(Answer.class);
      // Thiếu một danh sách mà coi là rỗng thì người bị chặn đọc được bài.
      if (answer == null
          || answer.friendIds() == null
          || answer.followingIds() == null
          || answer.blockedIds() == null) {
        throw new DependencyUnavailableException(new IllegalStateException("Circle trả thiếu"));
      }
      return new Circle(
          users(answer.friendIds()), users(answer.followingIds()), users(answer.blockedIds()));
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của user-service.
      throw new DependencyUnavailableException(e);
    } finally {
      calls.release();
    }
  }

  private Circle remembered(UserId user) {
    try {
      byte[] value = binaryRedis.opsForValue().get(key(user));
      return value == null ? null : decode(value);
    } catch (DataAccessException e) {
      log.debug("Không đọc được cache Circle");
      return null;
    }
  }

  private void remember(UserId user, Circle circle) {
    try {
      binaryRedis.opsForValue().set(key(user), encode(circle), TTL);
    } catch (DataAccessException e) {
      log.debug("Không ghi được cache Circle");
    }
  }

  // Ba danh sách nối nhau: số người (4 byte) rồi mỗi người 16 byte.
  private static byte[] encode(Circle circle) {
    var lists = List.of(circle.friends(), circle.following(), circle.blocked());
    var buffer = ByteBuffer.allocate(lists.stream().mapToInt(it -> 4 + 16 * it.size()).sum());
    for (var list : lists) {
      buffer.putInt(list.size());
      for (var user : list) {
        buffer.putLong(user.value().getMostSignificantBits());
        buffer.putLong(user.value().getLeastSignificantBits());
      }
    }
    return buffer.array();
  }

  /** Trả {@code null} khi giá trị không đúng dạng, để hỏi lại. */
  private static Circle decode(byte[] value) {
    var buffer = ByteBuffer.wrap(value);
    var friends = read(buffer);
    var following = read(buffer);
    var blocked = read(buffer);
    return friends == null || following == null || blocked == null || buffer.hasRemaining()
        ? null
        : new Circle(friends, following, blocked);
  }

  private static Set<UserId> read(ByteBuffer buffer) {
    if (buffer.remaining() < 4) {
      return null;
    }
    int size = buffer.getInt();
    if (size < 0 || size > buffer.remaining() / 16) {
      return null;
    }
    var users = new UUID[size];
    for (int i = 0; i < size; i++) {
      users[i] = new UUID(buffer.getLong(), buffer.getLong());
    }
    return users(List.of(users));
  }

  private static Set<UserId> users(List<UUID> ids) {
    return ids.stream().map(UserId::new).collect(Collectors.toUnmodifiableSet());
  }

  private static String key(UserId user) {
    return KEY + user.value();
  }
}
