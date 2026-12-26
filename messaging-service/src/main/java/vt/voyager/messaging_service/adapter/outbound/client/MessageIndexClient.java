package vt.voyager.messaging_service.adapter.outbound.client;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.messaging_service.application.port.outbound.MessageIndexPort;
import vt.voyager.messaging_service.domain.exception.DependencyUnavailableException;
import vt.voyager.messaging_service.domain.value.SearchCursor;
import vt.voyager.messaging_service.domain.value.SearchTerm;

/** Hỏi recommend-service. Từ khoá đi trong thân yêu cầu; không vào log hay exception. */
@Component
@RequiredArgsConstructor
public class MessageIndexClient implements MessageIndexPort {
  private static final Duration MAX_WAIT = Duration.ofMillis(500);

  private record Query(String query, List<UUID> conversationIds, Position after, int size) {}

  private record Position(Instant sentAt, UUID conversationId, long seq) {}

  private record Answer(List<Position> items) {}

  private final RestClient internalServices;

  /** recommend-service treo thì người đến sau bỏ cuộc sau nửa giây thay vì xếp hàng. */
  private final Semaphore calls = new Semaphore(8);

  @Override
  public List<SearchCursor> find(
      SearchTerm term, List<UUID> conversationIds, SearchCursor after, int limit) {
    try {
      if (!calls.tryAcquire(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        throw new DependencyUnavailableException(new TimeoutException("Quá nhiều lời gọi đang chờ"));
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DependencyUnavailableException(e);
    }
    try {
      var from =
          after == null
              ? null
              : new Position(after.sentAt(), after.conversationId(), after.seq());
      var answer =
          internalServices
              .post()
              .uri("http://recommend-service/internal/search/messages")
              .body(new Query(term.value(), conversationIds, from, limit))
              .retrieve()
              .body(Answer.class);
      if (answer == null || answer.items() == null) {
        throw new DependencyUnavailableException(new IllegalStateException("Câu trả lời rỗng"));
      }
      return answer.items().stream()
          .map(it -> new SearchCursor(it.sentAt(), it.conversationId(), it.seq()))
          .toList();
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // Chỉ giữ loại lỗi: thân trả lời của bên kia có thể nhắc lại từ khoá.
      throw new DependencyUnavailableException(
          new IllegalStateException(e.getClass().getSimpleName()));
    } finally {
      calls.release();
    }
  }
}
