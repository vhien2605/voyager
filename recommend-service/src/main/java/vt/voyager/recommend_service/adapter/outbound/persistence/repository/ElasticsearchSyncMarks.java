package vt.voyager.recommend_service.adapter.outbound.persistence.repository;

import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.call;
import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.within;

import co.elastic.clients.elasticsearch.ElasticsearchAsyncClient;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;
import vt.voyager.recommend_service.domain.exception.SearchUnavailableException;
import vt.voyager.recommend_service.domain.repository.SyncMarkRepository;

/** Mốc nằm cùng Elasticsearch: mất dữ liệu ở đó là mất cả mốc, nên chỉ mục được dựng lại. */
@Repository
@RequiredArgsConstructor
public class ElasticsearchSyncMarks implements SyncMarkRepository {
  private static final String INDEX = "sync-marks";

  /** {@code mark} null: đang dựng lại. */
  private record Stored(Long mark) {}

  private final ElasticsearchClient client;
  private final ElasticsearchAsyncClient async;

  @Override
  public Optional<SyncMark> find(String source) {
    try {
      var found = within(async.get(g -> g.index(INDEX).id(source), Stored.class));
      return Optional.ofNullable(found.source())
          .map(
              it ->
                  it.mark() == null
                      ? SyncMark.unknown(source)
                      : SyncMark.restore(source, Instant.ofEpochMilli(it.mark())));
    } catch (SearchUnavailableException e) {
      if (e.getCause() instanceof ElasticsearchException error
          && "index_not_found_exception".equals(error.error().type())) {
        return Optional.empty();
      }
      throw e;
    }
  }

  @Override
  public void save(SyncMark mark) {
    Map<String, Object> stored =
        mark.mark() == null ? Map.of() : Map.of("mark", mark.mark().toEpochMilli());
    call(() -> client.index(i -> i.index(INDEX).id(mark.id()).document(stored)));
  }
}
