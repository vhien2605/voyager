package vt.voyager.recommend_service.adapter.outbound.persistence.repository;

import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.call;
import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.within;

import co.elastic.clients.elasticsearch.ElasticsearchAsyncClient;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOptions;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.VersionType;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import java.io.IOException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Repository;
import vt.voyager.recommend_service.adapter.configuration.PurgeProperties;
import vt.voyager.recommend_service.application.dto.MessageHit;
import vt.voyager.recommend_service.application.port.outbound.IndexPort;
import vt.voyager.recommend_service.application.port.outbound.MessageMatchPort;
import vt.voyager.recommend_service.domain.aggregate.MessageCopy;
import vt.voyager.recommend_service.domain.repository.MessageCopyRepository;
import vt.voyager.recommend_service.domain.value.MessageRef;
import vt.voyager.recommend_service.domain.value.SearchTerm;

/**
 * Chỉ mục {@code messages-v1} sau tên {@code messages}. Dùng thẳng {@link ElasticsearchClient}:
 * {@code ElasticsearchOperations} không xoá theo lô kèm phiên bản ngoài và không gộp file được.
 */
@Repository
@RequiredArgsConstructor
public class ElasticsearchMessageIndex implements MessageCopyRepository, MessageMatchPort, IndexPort {
  private static final String INDEX = "messages-v1";
  private static final String ALIAS = "messages";
  private static final int CONFLICT = 409;

  private final ElasticsearchClient client;
  private final ElasticsearchAsyncClient async;
  private final PurgeProperties purge;

  @Override
  public void saveAll(Collection<MessageCopy> copies) {
    if (copies.isEmpty()) {
      return;
    }
    // Lệnh xoá trong bulk tự tạo chỉ mục sai cấu trúc khi tên chưa có, require_alias không chặn.
    if (!exists()) {
      throw new IllegalStateException("Chưa có chỉ mục");
    }
    var operations = copies.stream().map(ElasticsearchMessageIndex::operation).toList();
    var response = call(() -> client.bulk(b -> b.requireAlias(true).operations(operations)));
    var failed =
        response.items().stream()
            // Đụng phiên bản: chỉ mục đã có bản bằng hoặc mới hơn.
            .filter(it -> it.error() != null && it.status() != CONFLICT)
            .toList();
    if (!failed.isEmpty()) {
      // Chỉ số lượng và loại lỗi: lý do chi tiết có thể chứa chữ của tin.
      throw new IllegalStateException(
          "Không ghi được " + failed.size() + " bản sao: " + failed.getFirst().error().type());
    }
  }

  private static BulkOperation operation(MessageCopy copy) {
    var ref = copy.id();
    String id = ref.conversationId() + ":" + ref.seq();
    if (copy.isRemoved()) {
      return BulkOperation.of(
          o ->
              o.delete(
                  d ->
                      d.index(ALIAS)
                          .id(id)
                          .version(copy.version())
                          .versionType(VersionType.External)));
    }
    Map<String, Object> document = document(ref, copy);
    return BulkOperation.of(
        o ->
            o.index(
                i ->
                    i.index(ALIAS)
                        .id(id)
                        .version(copy.version())
                        .versionType(VersionType.External)
                        .document(document)));
  }

  private static Map<String, Object> document(MessageRef ref, MessageCopy copy) {
    return Map.of(
        "conversationId", ref.conversationId().toString(),
        "seq", ref.seq(),
        "sentAt", copy.sentAt().toEpochMilli(),
        "text", copy.text().value());
  }

  @Override
  public void removeConversations(Collection<UUID> conversations) {
    if (conversations.isEmpty()) {
      return;
    }
    call(
        () -> {
          // Xoá theo truy vấn chỉ thấy bản đã làm mới.
          client.indices().refresh(r -> r.index(ALIAS));
          var response =
              client.deleteByQuery(d -> d.index(ALIAS).refresh(true).query(in(conversations)));
          if (!response.failures().isEmpty()) {
            throw new IOException("Xoá bản sao của cuộc trò chuyện chưa hết");
          }
          return response;
        });
  }

  private static Query in(Collection<UUID> conversations) {
    var values = conversations.stream().map(it -> FieldValue.of(it.toString())).toList();
    return Query.of(q -> q.terms(t -> t.field("conversationId").terms(v -> v.value(values))));
  }

  @Override
  public List<MessageHit> match(
      SearchTerm term, List<UUID> conversations, MessageHit after, int size) {
    String text = term.folded().value();
    // Từ 3 ký tự: cả chuỗi cụm 3 liền nhau, tức là chuỗi con. 2 ký tự: đúng một cụm 2.
    Query matching =
        term.length() < 3
            ? Query.of(q -> q.match(m -> m.field("text.pairs").query(text)))
            : Query.of(q -> q.matchPhrase(m -> m.field("text").query(text)));
    var request =
        new SearchRequest.Builder()
            .index(ALIAS)
            .size(size)
            .allowPartialSearchResults(false)
            .trackTotalHits(t -> t.enabled(false))
            .source(s -> s.fetch(false))
            .query(q -> q.bool(b -> b.filter(in(conversations), matching)))
            .sort(Stream.of("sentAt", "conversationId", "seq").map(this::descending).toList());
    if (after != null) {
      request.searchAfter(
          FieldValue.of(after.sentAt().toEpochMilli()),
          FieldValue.of(after.conversationId().toString()),
          FieldValue.of(after.seq()));
    }
    return within(async.search(request.build(), Void.class)).hits().hits().stream()
        .map(
            hit ->
                new MessageHit(
                    UUID.fromString(hit.sort().get(1).stringValue()),
                    hit.sort().get(2).longValue(),
                    Instant.ofEpochMilli(hit.sort().get(0).longValue())))
        .toList();
  }

  private SortOptions descending(String field) {
    return SortOptions.of(s -> s.field(f -> f.field(field).order(SortOrder.Desc)));
  }

  @Override
  public boolean exists() {
    return call(() -> client.indices().existsAlias(e -> e.name(ALIAS)).value());
  }

  @Override
  public void recreate() {
    call(
        () -> {
          client.indices().delete(d -> d.index(INDEX).ignoreUnavailable(true));
          try (var definition = new ClassPathResource("messages-index.json").getInputStream()) {
            return client.indices().create(c -> c.index(INDEX).withJson(definition));
          }
        });
  }

  @Override
  public long expungeDeleted() {
    long left = expungeOnce();
    // Elasticsearch giữ bản đã xoá thêm một lúc (retention lease), nên phải gộp lại sau đó.
    for (int attempt = 1; left > 0 && attempt < purge.attempts(); attempt++) {
      try {
        Thread.sleep(purge.pause());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        break;
      }
      left = expungeOnce();
    }
    return left;
  }

  private long expungeOnce() {
    return call(
        () -> {
          client.indices().flush(f -> f.index(INDEX).force(true).waitIfOngoing(true));
          client.indices().forcemerge(f -> f.index(INDEX).onlyExpungeDeletes(true));
          client.indices().refresh(r -> r.index(INDEX));
          return client
              .indices()
              .stats(s -> s.index(INDEX))
              .indices()
              .get(INDEX)
              .primaries()
              .docs()
              .deleted();
        });
  }
}
