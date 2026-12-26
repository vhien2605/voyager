package vt.voyager.user_service.adapter.outbound.client;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestClient;
import vt.voyager.user_service.application.port.outbound.PeopleIndexPort;
import vt.voyager.user_service.domain.value.UserId;

/**
 * Gọi {@code /internal/search/people}. Không hỏi được, hay câu hỏi nằm ngoài giới hạn của chỉ mục,
 * đều trả rỗng để đường dự phòng lo. Bean khai ở cấu hình, cùng {@link RestClient} riêng của nó.
 */
@Slf4j
@RequiredArgsConstructor
public class RecommendPeopleAdapter implements PeopleIndexPort {
  private static final String URL = "http://recommend-service/internal/search/people";
  private static final int CALLS = 16;
  private static final long CALL_WAIT_MS = 200;
  /** Elasticsearch không trả quá kết quả thứ 10.000. */
  private static final int WINDOW = 10_000;
  /** Cùng trần với các API tìm nội bộ khác của recommend-service. */
  private static final int MAX_EXCLUDED = 10_000;
  private static final int MAX_TEXT = 100;

  private record Found(List<UUID> userIds) {}

  private final RestClient http;
  /** Chưa đặt secret của client thì không gọi: chắc chắn bị từ chối. */
  private final boolean configured;

  private final Semaphore calls = new Semaphore(CALLS);

  @Override
  public Optional<List<UserId>> search(
      String foldedText, Collection<UserId> excluded, long from, int size) {
    if (!configured
        || from + size > WINDOW
        || excluded.size() > MAX_EXCLUDED
        || foldedText.codePointCount(0, foldedText.length()) > MAX_TEXT) {
      return Optional.empty();
    }
    try {
      if (!calls.tryAcquire(CALL_WAIT_MS, TimeUnit.MILLISECONDS)) {
        return Optional.empty();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    }
    try {
      var body =
          Map.of(
              "text", foldedText,
              "excludedUserIds", excluded.stream().map(UserId::value).toList(),
              "from", from,
              "size", size);
      var found = http.post().uri(URL).body(body).retrieve().body(Found.class);
      return Optional.of(
          Objects.requireNonNull(Objects.requireNonNull(found).userIds()).stream()
              .map(UserId::new)
              .toList());
    } catch (RuntimeException e) {
      // Chỉ loại lỗi: nội dung có thể chứa mẩu tên đang tìm.
      log.warn("Chỉ mục người chưa trả lời: {}", e.getClass().getSimpleName());
      return Optional.empty();
    } finally {
      calls.release();
    }
  }
}
