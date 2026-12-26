package vt.voyager.recommend_service.adapter.outbound.persistence.repository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import vt.voyager.recommend_service.domain.exception.SearchUnavailableException;

/** Đổi lỗi kiểm tra được của client Elasticsearch, và chờ có hạn. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ElasticsearchCalls {
  private static final Duration SEARCH_WAIT = Duration.ofMillis(1_500);

  interface Call<T> {
    T run() throws IOException;
  }

  static <T> T call(Call<T> call) {
    try {
      return call.run();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static <T> T within(CompletableFuture<T> answer) {
    return within(answer, SEARCH_WAIT);
  }

  static <T> T within(CompletableFuture<T> answer, Duration wait) {
    try {
      return answer.get(wait.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new SearchUnavailableException(e);
    } catch (ExecutionException e) {
      throw new SearchUnavailableException(e.getCause());
    } catch (TimeoutException e) {
      answer.cancel(true);
      throw new SearchUnavailableException(e);
    }
  }
}
