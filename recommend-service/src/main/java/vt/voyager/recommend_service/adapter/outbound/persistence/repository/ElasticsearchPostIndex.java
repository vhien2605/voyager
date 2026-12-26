package vt.voyager.recommend_service.adapter.outbound.persistence.repository;

import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.call;
import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.within;
import co.elastic.clients.elasticsearch.ElasticsearchAsyncClient;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Conflicts;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.VersionType;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Repository;
import vt.voyager.recommend_service.adapter.configuration.PurgeProperties;
import vt.voyager.recommend_service.application.dto.PostHit;
import vt.voyager.recommend_service.application.dto.PostQuery;
import vt.voyager.recommend_service.application.port.outbound.PostIndexPort;
import vt.voyager.recommend_service.application.port.outbound.PostMatchPort;
import vt.voyager.recommend_service.domain.aggregate.PostCopy;
import vt.voyager.recommend_service.domain.repository.PostCopyRepository;
import vt.voyager.recommend_service.domain.value.IndexFailure;

/**
 * Chỉ mục {@code posts-v1} sau tên {@code posts}. Mọi lệnh ghi và xoá mang Index version với
 * {@code external_gte}: lệnh tới muộn không đè và không xoá bản mới hơn.
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class ElasticsearchPostIndex implements PostCopyRepository, PostMatchPort, PostIndexPort {
  static final String ALIAS = "posts";
  private static final String INDEX = "posts-v1";
  private static final Duration WRITE_WAIT = Duration.ofSeconds(2);
  private static final String SORT_DATE = "strict_date_optional_time_nanos";
  private static final int CONFLICT = 409;
  private static final int BAD_REQUEST = 400;

  private final ElasticsearchClient client;
  private final ElasticsearchAsyncClient async;
  private final PurgeProperties purge;
  private final Clock clock;

  @Override
  public Map<UUID, IndexFailure> saveAll(Collection<PostCopy> copies, boolean searchable) {
    if (copies.isEmpty()) {
      return Map.of();
    }
    var operations = copies.stream().map(this::operation).toList();
    var response =
        within(
            async.bulk(
                b ->
                    b.requireAlias(true)
                        .refresh(searchable ? Refresh.WaitFor : Refresh.False)
                        .operations(operations)),
            WRITE_WAIT);
    var failures = new HashMap<UUID, IndexFailure>();
    for (var item : response.items()) {
      // Đụng phiên bản: chỉ mục đã có bản mới hơn.
      if (item.error() != null && item.status() != CONFLICT) {
        var failure =
            "cluster_block_exception".equals(item.error().type())
                ? IndexFailure.READ_ONLY
                : item.status() == BAD_REQUEST ? IndexFailure.INVALID : IndexFailure.TEMPORARY;
        // Chỉ loại lỗi: lý do chi tiết có thể chứa chữ của bài.
        log.warn("Chưa ghi được một bản sao: {}", item.error().type());
        failures.put(UUID.fromString(item.id()), failure);
      }
    }
    return failures;
  }

  private BulkOperation operation(PostCopy copy) {
    String id = copy.id().toString();
    if (copy.isRemoved()) {
      return BulkOperation.of(
          o ->
              o.delete(
                  d ->
                      d.index(ALIAS)
                          .id(id)
                          .version(copy.version())
                          .versionType(VersionType.ExternalGte)));
    }
    var document = new HashMap<String, Object>();
    document.put("id", id);
    document.put("words", copy.words());
    document.put("hashtags", copy.hashtags());
    document.put("topics", copy.topics().stream().map(Enum::name).toList());
    document.put("author", copy.authorId().toString());
    document.put("createdAt", copy.createdAt().toString());
    document.put("visibility", copy.visibility());
    document.put("published", copy.published());
    document.put("broken", copy.broken());
    document.put("shared", copy.shared());
    document.put("people", copy.people());
    document.put("writtenAt", clock.millis());
    return BulkOperation.of(
        o ->
            o.index(
                i ->
                    i.index(ALIAS)
                        .id(id)
                        .version(copy.version())
                        .versionType(VersionType.ExternalGte)
                        .document(document)));
  }

  @Override
  public void removeWrittenBefore(Instant began) {
    removeOlder(client, ALIAS, began);
  }

  /** Xoá theo truy vấn các bản có giờ ghi trước {@code began}. */
  static void removeOlder(ElasticsearchClient client, String index, Instant began) {
    call(
        () -> {
          // Xoá theo truy vấn chỉ thấy bản đã làm mới.
          client.indices().refresh(r -> r.index(index));
          var response =
              client.deleteByQuery(
                  d ->
                      d.index(index)
                          .conflicts(Conflicts.Proceed)
                          .refresh(true)
                          .query(
                              q ->
                                  q.range(
                                      r ->
                                          r.date(
                                              it ->
                                                  it.field("writtenAt")
                                                      .lt(began.toString())))));
          if (!response.failures().isEmpty()) {
            throw new IOException("Xoá bản sao cũ chưa hết");
          }
          return response;
        });
  }

  @Override
  public List<PostHit> match(PostQuery query) {
    var bool = new BoolQuery.Builder();
    for (String word : query.words()) {
      bool.filter(f -> f.term(t -> t.field("words").value(word)));
    }
    bool.mustNot(terms("author", query.excludedAuthorIds()));
    bool.should(s -> s.term(t -> t.field("visibility").value("PUBLIC")));
    bool.should(
        s ->
            s.bool(
                b ->
                    b.filter(f -> f.term(t -> t.field("visibility").value("FRIENDS")))
                        .filter(terms("author", query.friendIds()))));
    bool.should(s -> s.term(t -> t.field("author").value(query.viewerId().toString())));
    bool.minimumShouldMatch("1");
    var request =
        new SearchRequest.Builder()
            .index(ALIAS)
            .size(query.size())
            .allowPartialSearchResults(false)
            .trackTotalHits(t -> t.enabled(false))
            .source(s -> s.fetch(false))
            .query(bool.build()._toQuery())
            .sort(
                s ->
                    s.field(
                        f -> f.field("createdAt").order(SortOrder.Desc).format(SORT_DATE)))
            .sort(s -> s.field(f -> f.field("id").order(SortOrder.Desc)));
    var after = query.after();
    if (after != null) {
      request.searchAfter(
          FieldValue.of(after.createdAt().toString()), FieldValue.of(after.id().toString()));
    }
    return within(async.search(request.build(), Void.class)).hits().hits().stream()
        .map(
            hit ->
                new PostHit(
                    UUID.fromString(hit.sort().get(1).stringValue()),
                    Instant.parse(hit.sort().get(0).stringValue())))
        .toList();
  }

  static Query terms(String field, Collection<?> values) {
    var list = values.stream().map(it -> FieldValue.of(it.toString())).toList();
    return Query.of(q -> q.terms(t -> t.field(field).terms(v -> v.value(list))));
  }

  @Override
  public boolean exists() {
    return within(async.indices().existsAlias(e -> e.name(ALIAS)), WRITE_WAIT).value();
  }

  @Override
  public void create() {
    try (var definition = new ClassPathResource("posts-index.json").getInputStream()) {
      within(async.indices().create(c -> c.index(INDEX).withJson(definition)), WRITE_WAIT);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  public long expungeDeleted() {
    return ElasticsearchPurge.expunge(client, INDEX, purge);
  }
}
