package vt.voyager.notification_service.adapter.outbound.client;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.notification_service.domain.exception.DirectoryUnavailableException;
import vt.voyager.notification_service.domain.port.UserDirectoryPort;
import vt.voyager.notification_service.domain.value.Person;
import vt.voyager.notification_service.domain.value.UserId;

/** Hỏi API nội bộ của user-service, cache Redis 60 giây. Redis ngừng thì hỏi thẳng. */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserDirectoryClient implements UserDirectoryPort {
  private static final int MAX_IDS = 100;
  private static final Duration TTL = Duration.ofSeconds(60);
  private static final Duration MAX_WAIT = Duration.ofSeconds(2);
  private static final String KEY = "user-summary:";

  /** Nhớ cả người không có, để không hỏi lại liên tục về tài khoản bị khoá. */
  private static final String ABSENT = "-";

  private record Avatar(String url512, String url128) {}

  private record Summary(UUID userId, String username, String displayName, Avatar avatar) {}

  private final RestClient userService;
  private final StringRedisTemplate redis;
  private final JsonMapper json;

  /** Cùng giới hạn với hỏi danh sách bạn (ADR-006); chờ có hạn để user-service treo không xếp hàng mãi. */
  private final Semaphore calls = new Semaphore(8);

  @Override
  public Map<UserId, Person> find(Collection<UserId> users) {
    var found = new HashMap<UserId, Person>();
    var missing = new ArrayList<UserId>();
    var ids = List.copyOf(users);
    List<String> cached = cached(ids);
    for (int i = 0; i < ids.size(); i++) {
      String value = cached.isEmpty() ? null : cached.get(i);
      if (value == null) {
        missing.add(ids.get(i));
      } else if (!ABSENT.equals(value)) {
        found.put(ids.get(i), person(json.readValue(value, Summary.class)));
      }
    }
    for (int start = 0; start < missing.size(); start += MAX_IDS) {
      try {
        ask(missing.subList(start, Math.min(start + MAX_IDS, missing.size())), found);
      } catch (DirectoryUnavailableException e) {
        throw new DirectoryUnavailableException(
            e.getCause(), found, missing.subList(start, missing.size()));
      }
    }
    return found;
  }

  private void ask(List<UserId> ids, Map<UserId, Person> found) {
    List<Summary> answers = summaries(ids);
    var entries = new HashMap<UserId, String>();
    ids.forEach(id -> entries.put(id, ABSENT));
    for (var answer : answers) {
      var person = person(answer);
      found.put(person.userId(), person);
      entries.put(person.userId(), json.writeValueAsString(answer));
    }
    remember(entries);
  }

  private List<Summary> summaries(List<UserId> ids) {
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
          .uri(
              "http://user-service/internal/users/summaries?ids={ids}",
              ids.stream().map(it -> it.value().toString()).collect(Collectors.joining(",")))
          .retrieve()
          .body(new ParameterizedTypeReference<List<Summary>>() {});
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của user-service.
      throw new DirectoryUnavailableException(e);
    } finally {
      calls.release();
    }
  }

  private List<String> cached(List<UserId> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    try {
      return redis.opsForValue().multiGet(ids.stream().map(UserDirectoryClient::key).toList());
    } catch (DataAccessException e) {
      return List.of();
    }
  }

  private void remember(Map<UserId, String> entries) {
    try {
      entries.forEach((id, value) -> redis.opsForValue().set(key(id), value, TTL));
    } catch (DataAccessException e) {
      log.debug("Không ghi được cache tên người dùng: {}", e.getMessage());
    }
  }

  private static String key(UserId id) {
    return KEY + id.value();
  }

  private static Person person(Summary it) {
    return new Person(
        new UserId(it.userId()),
        it.username(),
        it.displayName(),
        it.avatar().url512(),
        it.avatar().url128());
  }
}
