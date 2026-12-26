package vt.voyager.community_service.adapter.outbound.client;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.community_service.application.dto.HashtagCount;
import vt.voyager.community_service.application.dto.RecommendationQuery;
import vt.voyager.community_service.application.port.outbound.SearchIndexPort;
import vt.voyager.community_service.domain.exception.SearchUnavailableException;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Hỏi recommend-service. Từ khoá đi trong thân yêu cầu; không vào log hay exception. */
@Component
@RequiredArgsConstructor
public class SearchIndexClient implements SearchIndexPort {
  private static final Duration MAX_WAIT = Duration.ofMillis(500);

  private record Position(Instant createdAt, UUID id) {}

  private record PostQuery(
      List<String> words,
      UUID viewerId,
      List<UUID> friendIds,
      List<UUID> excludedAuthorIds,
      Position after,
      int size) {}

  private record PostAnswer(List<Position> items) {}

  private record HashtagQuery(String prefix, Set<String> excludedTags, int size) {}

  private record TrendingQuery(Set<String> excludedTags, int minPeople, int size) {}

  private record HashtagAnswer(List<HashtagCount> items) {}

  private record RecommendationAnswer(List<UUID> postIds) {}

  private final RestClient recommendService;

  /** Cho bảng tin: chỉ chờ 1 giây, chung số lời gọi đang chờ với tìm kiếm. */
  private final RestClient feedServices;

  /** recommend-service treo thì người đến sau bỏ cuộc thay vì giữ hết luồng. */
  private final Semaphore calls = new Semaphore(32);

  @Override
  public List<PostPosition> posts(
      List<String> words, Viewer viewer, PostPosition after, int size) {
    var query =
        new PostQuery(
            words,
            viewer.user().value(),
            ids(viewer.circle().friends()),
            ids(viewer.circle().blocked()),
            after == null ? null : new Position(after.createdAt(), after.postId()),
            size);
    return search("posts", query, PostAnswer.class).items().stream()
        .map(it -> new PostPosition(it.createdAt(), it.id()))
        .toList();
  }

  @Override
  public List<HashtagCount> hashtags(String prefix, Set<String> excluded, int size) {
    var query = new HashtagQuery(prefix, excluded, size);
    return search("hashtags", query, HashtagAnswer.class).items();
  }

  @Override
  public List<HashtagCount> trending(Set<String> excluded, int minPeople, int size) {
    var query = new TrendingQuery(excluded, minPeople, size);
    return search("trending", query, HashtagAnswer.class).items();
  }

  @Override
  public List<UUID> recommendations(RecommendationQuery query) {
    var ids =
        ask(feedServices, "recommendations/posts", query, RecommendationAnswer.class).postIds();
    if (ids == null) {
      throw new SearchUnavailableException(new IllegalStateException("Câu trả lời thiếu"));
    }
    return ids;
  }

  private <T> T search(String what, Object query, Class<T> type) {
    return ask(recommendService, "search/" + what, query, type);
  }

  private <T> T ask(RestClient client, String path, Object query, Class<T> type) {
    try {
      if (!calls.tryAcquire(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        throw new SearchUnavailableException(new TimeoutException("Quá nhiều lời gọi đang chờ"));
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new SearchUnavailableException(e);
    }
    try {
      var answer =
          client
              .post()
              .uri("http://recommend-service/internal/" + path)
              .body(query)
              .retrieve()
              .body(type);
      if (answer == null) {
        throw new SearchUnavailableException(new IllegalStateException("Câu trả lời rỗng"));
      }
      return answer;
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào. Chỉ giữ loại lỗi: thân trả lời của bên
      // kia có thể nhắc lại từ khoá.
      throw new SearchUnavailableException(
          new IllegalStateException(e.getClass().getSimpleName()));
    } finally {
      calls.release();
    }
  }

  private static List<UUID> ids(Set<UserId> users) {
    return users.stream().map(UserId::value).toList();
  }
}
