package vt.voyager.community_service.adapter.outbound.client;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.community_service.domain.exception.DependencyUnavailableException;
import vt.voyager.community_service.domain.port.MessageablePort;
import vt.voyager.community_service.domain.value.Messageable;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Hỏi user-service, chỉ nhớ câu trả lời "được", theo cặp, 55 giây (cộng thời gian gọi vẫn dưới 60).
 * Không nhớ lời từ chối, nên kết bạn lại là nhắn được ngay. Redis ngừng thì hỏi thẳng.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MessageableClient implements MessageablePort {
  private static final Duration TTL = Duration.ofSeconds(55);
  private static final Duration MAX_WAIT = Duration.ofMillis(500);
  private static final String KEY = "community:messageable:";

  private record Answer(UUID userId, boolean allowed, boolean blockedByMe) {}

  private final RestClient userService;
  private final StringRedisTemplate redis;

  /** user-service treo thì người đến sau bỏ cuộc sau nửa giây thay vì xếp hàng. */
  private final Semaphore calls = new Semaphore(8);

  @Override
  public Messageable between(UserId me, UserId other) {
    String key = key(me, other);
    try {
      if (redis.hasKey(key)) {
        return new Messageable(true, false);
      }
    } catch (DataAccessException e) {
      log.debug("Không đọc được cache Messageable");
    }
    Answer answer = ask(me, other);
    if (answer.allowed()) {
      try {
        redis.opsForValue().set(key, "1", TTL);
      } catch (DataAccessException e) {
        log.debug("Không ghi được cache Messageable");
      }
    }
    return new Messageable(answer.allowed(), answer.blockedByMe());
  }

  /** Lỗi Redis để nguyên cho listener thử lại. */
  @Override
  public void forget(UserId one, UserId other) {
    redis.delete(key(one, other));
  }

  private Answer ask(UserId me, UserId other) {
    try {
      if (!calls.tryAcquire(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        throw new DependencyUnavailableException(new TimeoutException("Quá nhiều lời gọi đang chờ"));
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DependencyUnavailableException(e);
    }
    try {
      List<Answer> answers =
          userService
              .get()
              .uri(
                  "http://user-service/internal/social/users/{me}/messageable?ids={other}",
                  me.value(),
                  other.value())
              .retrieve()
              .body(new ParameterizedTypeReference<List<Answer>>() {});
      if (answers == null || answers.isEmpty()) {
        throw new DependencyUnavailableException(new IllegalStateException("Câu trả lời rỗng"));
      }
      return answers.getFirst();
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của user-service.
      throw new DependencyUnavailableException(e);
    } finally {
      calls.release();
    }
  }

  private static String key(UserId one, UserId other) {
    String first = one.value().toString();
    String second = other.value().toString();
    return KEY
        + (first.compareTo(second) < 0 ? first + ":" + second : second + ":" + first);
  }
}
