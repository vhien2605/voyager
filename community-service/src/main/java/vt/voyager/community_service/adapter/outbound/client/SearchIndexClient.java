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

  /** Cho bảng tin: chỉ chờ 1 giây. */
  private final RestClient feedServices;

  // recommend-service treo thì người đến sau bỏ cuộc thay vì giữ hết luồng. Mỗi loại chỗ riêng
  // (ADR-012): đợt mở bảng tin không làm tìm kiếm báo lỗi.
  private final Semaphore postSearches = new Semaphore(12);
  private final Semaphore hashtagCalls = new Semaphore(8);
  private final Semaphore rankings = new Semaphore(12);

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
    return search(postSearches, "posts", query, PostAnswer.class).items().stream()
        .map(it -> new PostPosition(it.createdAt(), it.id()))
        .toList();
  }

  @Override
  public List<HashtagCount> hashtags(String prefix, Set<String> excluded, int size) {
    var query = new HashtagQuery(prefix, excluded, size);
    return search(hashtagCalls, "hashtags", query, HashtagAnswer.class).items();
  }

  @Override
  public List<HashtagCount> trending(Set<String> excluded, int minPeople, int size) {
    var query = new TrendingQuery(excluded, minPeople, size);
    return search(hashtagCalls, "trending", query, HashtagAnswer.class).items();
  }

  @Override
  public List<UUID> recommendations(RecommendationQuery query) {
    return rank(MAX_WAIT, query);
  }

  @Override
  public List<UUID> recommendationsIfFree(RecommendationQuery query) {
    return rank(Duration.ZERO, query);
  }

  private List<UUID> rank(Duration wait, RecommendationQuery query) {
    var ids =
        ask(
                rankings,
                wait,
                feedServices,
                "recommendations/posts",
                query,
                RecommendationAnswer.class)
            .postIds();
    if (ids == null) {
      throw new SearchUnavailableException(new IllegalStateException("Câu trả lời thiếu"));
    }
    return ids;
  }

  private <T> T search(Semaphore places, String what, Object query, Class<T> type) {
    return ask(places, MAX_WAIT, recommendService, "search/" + what, query, type);
  }

  private <T> T ask(
      Semaphore places,
      Duration wait,
      RestClient client,
      String path,
      Object query,
      Class<T> type) {
    try {
      if (!places.tryAcquire(wait.toMillis(), TimeUnit.MILLISECONDS)) {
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
      places.release();
    }
  }

  private static List<UUID> ids(Set<UserId> users) {
    return users.stream().map(UserId::value).toList();
  }
}
