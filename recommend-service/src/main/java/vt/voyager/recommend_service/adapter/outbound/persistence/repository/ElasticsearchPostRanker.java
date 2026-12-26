package vt.voyager.recommend_service.adapter.outbound.persistence.repository;

import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchCalls.within;
import static vt.voyager.recommend_service.adapter.outbound.persistence.repository.ElasticsearchPostIndex.terms;
import co.elastic.clients.elasticsearch.ElasticsearchAsyncClient;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.json.JsonData;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.recommend_service.adapter.configuration.RankingProperties;
import vt.voyager.recommend_service.application.dto.RankedPosts;
import vt.voyager.recommend_service.application.port.outbound.RankerPort;
import vt.voyager.recommend_service.domain.value.Recommendation;
import vt.voyager.recommend_service.domain.value.Signals;

/** Công thức của ADR-007 chạy trong Elasticsearch, trên các bản sao của {@code posts}. */
@Repository
@RequiredArgsConstructor
public class ElasticsearchPostRanker implements RankerPort {
  private static final Duration RANK_WAIT = Duration.ofMillis(800);
  /**
   * {@code _score} là tổng điểm của các tín hiệu khớp. Đoạn này chạy trên từng bài nên chỉ đọc hai
   * cột số: đọc mã bài hay người đăng ở đây làm cả câu chậm gấp bốn (ADR-007).
   */
  private static final String SCRIPT =
      """
      double age = Math.min(params.window,
          (params.now - doc['createdAt'].value.toInstant().toEpochMilli()) / 86400000.0);
      return _score + Math.log(doc['people'].value + 1.0) / Math.log(2)
          + (params.window - age) / params.halfLife;
      """;

  private final ElasticsearchAsyncClient async;
  private final RankingProperties weights;
  private final Clock clock;

  @Override
  public RankedPosts rank(
      Signals signals, List<UUID> excludedAuthorIds, List<UUID> excludedPostIds, int size) {
    Instant now = clock.instant();
    var eligible = new BoolQuery.Builder();
    eligible.filter(f -> f.term(t -> t.field("published").value(true)));
    eligible.filter(f -> f.term(t -> t.field("broken").value(false)));
    eligible.filter(f -> f.term(t -> t.field("shared").value(false)));
    eligible.filter(f -> f.term(t -> t.field("visibility").value("PUBLIC")));
    eligible.filter(
        f ->
            f.range(
                r -> r.date(d -> d.field("createdAt").gte(now.minus(weights.window()).toString()))));
    eligible.mustNot(terms("author", excludedAuthorIds));
    eligible.mustNot(terms("id", excludedPostIds));
    Query all = eligible.build()._toQuery();

    // Nhiều người quan tâm: cùng công thức, không tín hiệu nào.
    var popular = search(all, now, size);
    var fitting =
        signals.isEmpty()
            ? CompletableFuture.completedFuture(List.<Recommendation.Candidate>of())
            : search(withSignal(all, signals), now, size);
    return within(fitting.thenCombine(popular, RankedPosts::new), RANK_WAIT);
  }

  /** Một loại tín hiệu cộng trọng số một lần, dù khớp mấy giá trị; riêng chủ đề cộng từng cái. */
  private Query withSignal(Query eligible, Signals signals) {
    return Query.of(
        q ->
            q.bool(
                b -> {
                  b.filter(eligible).minimumShouldMatch("1");
                  signals
                      .interests()
                      .forEach(it -> b.should(worth("topics", List.of(it), weights.interest())));
                  signals
                      .styles()
                      .forEach(it -> b.should(worth("topics", List.of(it), weights.style())));
                  return b.should(worth("hashtags", signals.hashtags(), weights.hashtag()))
                      .should(worth("author", signals.authors(), weights.author()))
                      .should(worth("id", signals.friendPosts(), weights.friend()));
                }));
  }

  private static Query worth(String field, Collection<?> values, double weight) {
    return Query.of(
        q -> q.constantScore(c -> c.filter(terms(field, values)).boost((float) weight)));
  }

  private CompletableFuture<List<Recommendation.Candidate>> search(
      Query query, Instant now, int size) {
    var params =
        Map.of(
            "now", JsonData.of(now.toEpochMilli()),
            "window", JsonData.of((double) weights.window().toDays()),
            "halfLife", JsonData.of(weights.halfLife()));
    var request =
        new SearchRequest.Builder()
            .index(ElasticsearchPostIndex.ALIAS)
            .size(size)
            .allowPartialSearchResults(false)
            .trackTotalHits(t -> t.enabled(false))
            .source(s -> s.fetch(false))
            .docvalueFields(f -> f.field("author"))
            .query(
                q ->
                    q.scriptScore(
                        s ->
                            s.query(query)
                                .script(
                                    it ->
                                        it.source(src -> src.scriptString(SCRIPT))
                                            .params(params))))
            .sort(s -> s.score(it -> it.order(SortOrder.Desc)))
            .sort(s -> s.field(f -> f.field("createdAt").order(SortOrder.Desc)))
            .sort(s -> s.field(f -> f.field("id").order(SortOrder.Desc)))
            .build();
    return async.search(request, Void.class).thenApply(ElasticsearchPostRanker::candidates);
  }

  private static List<Recommendation.Candidate> candidates(SearchResponse<Void> response) {
    return response.hits().hits().stream()
        .map(
            hit ->
                new Recommendation.Candidate(
                    UUID.fromString(hit.id()),
                    UUID.fromString(
                        hit.fields()
                            .get("author")
                            .toJson()
                            .asJsonArray()
                            .getString(0))))
        .toList();
  }
}
