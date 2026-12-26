package vt.voyager.recommend_service.adapter.outbound.persistence.repository;

import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.within;

import co.elastic.clients.elasticsearch.ElasticsearchAsyncClient;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import co.elastic.clients.util.ObjectBuilder;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Repository;
import vt.voyager.recommend_service.application.dto.PeopleQuery;
import vt.voyager.recommend_service.application.port.outbound.PersonIndexPort;
import vt.voyager.recommend_service.application.port.outbound.PersonMatchPort;
import vt.voyager.recommend_service.domain.aggregate.PersonCopy;
import vt.voyager.recommend_service.domain.repository.PersonCopyRepository;

/**
 * Chỉ mục {@code people-v1} sau tên {@code people}. Tên được cắt thành từng cặp hai ký tự và tìm
 * theo cụm, nên khớp một mẩu bất kỳ như {@code like '%x%'}. Thứ tự phải giống câu SQL của
 * user-service: keyword xếp theo byte, mã viết thường xếp như kiểu uuid của PostgreSQL.
 */
@Repository
@RequiredArgsConstructor
public class ElasticsearchPersonIndex
    implements PersonCopyRepository, PersonMatchPort, PersonIndexPort {
  private static final String ALIAS = "people";
  private static final String INDEX = "people-v1";
  private static final Duration WRITE_WAIT = Duration.ofSeconds(2);
  /** user-service chỉ chờ 1 giây. */
  private static final Duration MATCH_WAIT = Duration.ofMillis(800);

  private final ElasticsearchClient client;
  private final ElasticsearchAsyncClient async;
  private final Clock clock;

  @Override
  public void saveAll(Collection<PersonCopy> copies) {
    if (copies.isEmpty()) {
      return;
    }
    var operations = copies.stream().map(this::operation).toList();
    var response =
        within(async.bulk(b -> b.requireAlias(true).operations(operations)), WRITE_WAIT);
    if (response.errors()) {
      // Không kèm lý do chi tiết: nó có thể chứa tên người.
      throw new IllegalStateException("Không ghi được bản sao người");
    }
  }

  private BulkOperation operation(PersonCopy copy) {
    String id = copy.id().toString();
    if (copy.isRemoved()) {
      return BulkOperation.of(o -> o.delete(d -> d.index(ALIAS).id(id)));
    }
    Map<String, Object> document =
        Map.of(
            "id", id,
            "nameKey", copy.nameKey(),
            "username", copy.username(),
            "locked", copy.locked(),
            "writtenAt", clock.millis());
    return BulkOperation.of(o -> o.index(i -> i.index(ALIAS).id(id).document(document)));
  }

  @Override
  public void removeWrittenBefore(Instant began) {
    ElasticsearchPostIndex.removeOlder(client, ALIAS, began);
  }

  @Override
  public List<UUID> match(PeopleQuery query) {
    String text = query.text().value();
    var response =
        within(
            async.search(
                s ->
                    s.index(ALIAS)
                        .from(query.from())
                        .size(query.size())
                        .allowPartialSearchResults(false)
                        .trackTotalHits(t -> t.enabled(false))
                        .source(src -> src.fetch(false))
                        .query(
                            q ->
                                q.bool(
                                    b ->
                                        b.filter(f -> f.term(t -> t.field("locked").value(false)))
                                            .filter(f -> f.bool(any -> matching(any, text)))
                                            .mustNot(
                                                ElasticsearchPostIndex.terms(
                                                    "id", query.excludedUserIds()))
                                            // Chỉ để chấm điểm: đúng username đứng đầu.
                                            .should(
                                                w ->
                                                    w.term(
                                                        t -> t.field("username").value(text)))))
                        .sort(o -> o.score(it -> it.order(SortOrder.Desc)))
                        .sort(o -> o.field(f -> f.field("nameKey").order(SortOrder.Asc)))
                        .sort(o -> o.field(f -> f.field("id").order(SortOrder.Asc))),
                Void.class),
            MATCH_WAIT);
    return response.hits().hits().stream().map(hit -> UUID.fromString(hit.id())).toList();
  }

  private static ObjectBuilder<BoolQuery> matching(BoolQuery.Builder any, String text) {
    // %, _, * và \ là ký tự thường: cả hai truy vấn đều không hiểu ký tự đại diện.
    return any.should(s -> s.matchPhrase(m -> m.field("nameKey.pairs").query(text)))
        .should(s -> s.prefix(p -> p.field("username").value(text)))
        .minimumShouldMatch("1");
  }

  @Override
  public boolean exists() {
    return within(async.indices().existsAlias(e -> e.name(ALIAS)), WRITE_WAIT).value();
  }

  @Override
  public void create() {
    try (var definition = new ClassPathResource("people-index.json").getInputStream()) {
      within(async.indices().create(c -> c.index(INDEX).withJson(definition)), WRITE_WAIT);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
