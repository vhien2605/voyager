package vt.voyager.recommend_service.adapter.outbound.persistence.repository;

import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.call;
import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.within;
import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchPostIndex.terms;
import co.elastic.clients.elasticsearch.ElasticsearchAsyncClient;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Repository;
import vt.voyager.recommend_service.application.dto.TagCount;
import vt.voyager.recommend_service.application.port.outbound.HashtagIndexPort;
import vt.voyager.recommend_service.application.port.outbound.HashtagMatchPort;
import vt.voyager.recommend_service.domain.aggregate.HashtagCopy;
import vt.voyager.recommend_service.domain.repository.HashtagCopyRepository;

/**
 * Chỉ mục {@code hashtags-v1}. Tên {@code hashtags} để tìm chỉ được gắn sau lượt đầu ghi đủ, nên
 * trong lúc dựng từ đầu thì tìm báo thử lại.
 */
@Repository
@RequiredArgsConstructor
public class ElasticsearchHashtagIndex
    implements HashtagCopyRepository, HashtagIndexPort, HashtagMatchPort {
  private static final String INDEX = "hashtags-v1";
  private static final String ALIAS = "hashtags";

  private record Stored(String tag, int people) {}

  private final ElasticsearchClient client;
  private final ElasticsearchAsyncClient async;
  private final Clock clock;

  @Override
  public void saveAll(Collection<HashtagCopy> copies) {
    if (copies.isEmpty()) {
      return;
    }
    var operations =
        copies.stream()
            .map(
                copy -> {
                  Map<String, Object> document =
                      Map.of(
                          "tag", copy.id(),
                          "people", copy.people(),
                          "score", copy.score(),
                          "writtenAt", clock.millis());
                  return BulkOperation.of(
                      o -> o.index(i -> i.index(INDEX).id(copy.id()).document(document)));
                })
            .toList();
    var response = call(() -> client.bulk(b -> b.operations(operations)));
    if (response.errors()) {
      throw new IllegalStateException("Không ghi được hashtag");
    }
  }

  @Override
  public void removeWrittenBefore(Instant began) {
    ElasticsearchPostIndex.removeOlder(client, INDEX, began);
  }

  @Override
  public boolean ready() {
    return call(() -> client.indices().existsAlias(e -> e.name(ALIAS)).value());
  }

  @Override
  public void prepare() {
    call(
        () -> {
          if (client.indices().exists(e -> e.index(INDEX)).value()) {
            return null;
          }
          try (var definition = new ClassPathResource("hashtags-index.json").getInputStream()) {
            return client.indices().create(c -> c.index(INDEX).withJson(definition));
          }
        });
  }

  @Override
  public void publish() {
    call(
        () -> {
          client.indices().refresh(r -> r.index(INDEX));
          return client.indices().putAlias(a -> a.index(INDEX).name(ALIAS));
        });
  }

  @Override
  public List<TagCount> startingWith(String prefix, List<String> excludedTags, int size) {
    return search(
        Query.of(q -> q.prefix(p -> p.field("tag").value(prefix))), excludedTags, size, "people");
  }

  @Override
  public List<TagCount> trending(List<String> excludedTags, int minPeople, int size) {
    return search(
        Query.of(
            q -> q.range(r -> r.number(n -> n.field("people").gte((double) minPeople)))),
        excludedTags,
        size,
        "score");
  }

  private List<TagCount> search(
      Query matching, List<String> excludedTags, int size, String order) {
    var response =
        within(
            async.search(
                s ->
                    s.index(ALIAS)
                        .size(size)
                        .allowPartialSearchResults(false)
                        .trackTotalHits(t -> t.enabled(false))
                        .source(src -> src.filter(f -> f.includes("tag", "people")))
                        .query(
                            q ->
                                q.bool(
                                    b ->
                                        b.filter(matching)
                                            .mustNot(terms("tag", excludedTags))))
                        .sort(o -> o.field(f -> f.field(order).order(SortOrder.Desc)))
                        .sort(o -> o.field(f -> f.field("tag").order(SortOrder.Asc))),
                Stored.class));
    return response.hits().hits().stream()
        .map(hit -> new TagCount(hit.source().tag(), hit.source().people()))
        .toList();
  }
}
