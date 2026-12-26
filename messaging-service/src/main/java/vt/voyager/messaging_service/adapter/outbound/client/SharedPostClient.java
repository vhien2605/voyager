package vt.voyager.messaging_service.adapter.outbound.client;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.messaging_service.domain.exception.DependencyUnavailableException;
import vt.voyager.messaging_service.domain.exception.PostUnavailableException;
import vt.voyager.messaging_service.domain.port.SharedPostPort;
import vt.voyager.messaging_service.domain.value.UserId;

/** Hỏi community-service mã bài gốc; quyền xem bài do bên đó quyết, lúc gửi, không nhớ lại. */
@Component
@RequiredArgsConstructor
public class SharedPostClient implements SharedPostPort {
  private static final Duration MAX_WAIT = Duration.ofMillis(500);

  private record Original(UUID postId) {}

  private final RestClient internalServices;

  /** community-service treo thì người đến sau bỏ cuộc sau nửa giây thay vì xếp hàng. */
  private final Semaphore calls = new Semaphore(8);

  @Override
  public UUID originalToSend(UserId sender, UUID postId) {
    try {
      if (!calls.tryAcquire(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        throw new DependencyUnavailableException(new TimeoutException("Quá nhiều lời gọi đang chờ"));
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DependencyUnavailableException(e);
    }
    try {
      var original =
          internalServices
              .get()
              .uri(
                  "http://community-service/internal/posts/{postId}/original?viewerId={viewer}",
                  postId,
                  sender.value())
              .retrieve()
              .body(Original.class);
      if (original == null || original.postId() == null) {
        throw new DependencyUnavailableException(new IllegalStateException("Câu trả lời rỗng"));
      }
      return original.postId();
    } catch (HttpClientErrorException.NotFound e) {
      throw new PostUnavailableException();
    } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
      // IllegalStateException: Eureka chưa có instance nào của community-service.
      throw new DependencyUnavailableException(e);
    } finally {
      calls.release();
    }
  }
}
