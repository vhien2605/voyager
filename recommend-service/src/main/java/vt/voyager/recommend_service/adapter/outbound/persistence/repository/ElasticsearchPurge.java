package vt.voyager.recommend_service.adapter.outbound.persistence.repository;

import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.call;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import vt.voyager.recommend_service.adapter.configuration.PurgeProperties;

/** Xoá hẳn các bản đã xoá khỏi file của một chỉ mục. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ElasticsearchPurge {

  /** Trả số bản đã xoá còn trong file. */
  static long expunge(ElasticsearchClient client, String index, PurgeProperties purge) {
    long left = expungeOnce(client, index);
    // Elasticsearch giữ bản đã xoá thêm một lúc (retention lease), nên phải gộp lại sau đó.
    for (int attempt = 1; left > 0 && attempt < purge.attempts(); attempt++) {
      try {
        Thread.sleep(purge.pause());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        break;
      }
      left = expungeOnce(client, index);
    }
    return left;
  }

  private static long expungeOnce(ElasticsearchClient client, String index) {
    return call(
        () -> {
          client.indices().flush(f -> f.index(index).force(true).waitIfOngoing(true));
          client.indices().forcemerge(f -> f.index(index).onlyExpungeDeletes(true));
          client.indices().refresh(r -> r.index(index));
          return client
              .indices()
              .stats(s -> s.index(index))
              .indices()
              .get(index)
              .primaries()
              .docs()
              .deleted();
        });
  }
}
