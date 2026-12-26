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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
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
  private static final String SCRIPT =
      """
      double age = Math.min(params.window,
          (params.now - doc['createdAt'].value.toInstant().toEpochMilli()) / 86400000.0);
      double score = Math.log(doc['people'].value + 1.0) / Math.log(2)
          + (params.window - age) / params.halfLife;
      for (t in doc['topics']) {
        if (params.interests.containsKey(t)) { score += params.interestWeight; }
        if (params.styles.containsKey(t)) { score += params.styleWeight; }
      }
      for (h in doc['hashtags']) {
        if (params.hashtags.containsKey(h)) { score += params.hashtagWeight; break; }
      }
      if (params.authors.containsKey(doc['author'].value)) { score += params.authorWeight; }
      if (params.friendPosts.containsKey(doc['id'].value)) { score += params.friendWeight; }
      return Math.max(0, score);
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
    var popular =
        search(all, Signals.of(List.of(), List.of(), List.of(), List.of(), List.of()), now, size);
    var fitting =
        signals.isEmpty()
            ? CompletableFuture.completedFuture(List.<Recommendation.Candidate>of())
            : search(withSignal(all, signals), signals, now, size);
    return within(fitting.thenCombine(popular, RankedPosts::new), RANK_WAIT);
  }

  private static Query withSignal(Query eligible, Signals signals) {
    var topics = new HashSet<>(signals.interests());
    topics.addAll(signals.styles());
    return Query.of(
        q ->
            q.bool(
                b ->
                    b.filter(eligible)
                        .should(terms("topics", topics))
                        .should(terms("hashtags", signals.hashtags()))
                        .should(terms("author", signals.authors()))
                        .should(terms("id", signals.friendPosts()))
                        .minimumShouldMatch("1")));
  }

  private CompletableFuture<List<Recommendation.Candidate>> search(
      Query query, Signals signals, Instant now, int size) {
    Map<String, JsonData> params =
        Map.ofEntries(
            Map.entry("now", JsonData.of(now.toEpochMilli())),
            Map.entry("window", JsonData.of((double) weights.window().toDays())),
            Map.entry("halfLife", JsonData.of(weights.halfLife())),
            Map.entry("interestWeight", JsonData.of(weights.interest())),
            Map.entry("styleWeight", JsonData.of(weights.style())),
            Map.entry("hashtagWeight", JsonData.of(weights.hashtag())),
            Map.entry("authorWeight", JsonData.of(weights.author())),
            Map.entry("friendWeight", JsonData.of(weights.friend())),
            Map.entry("interests", set(signals.interests())),
            Map.entry("styles", set(signals.styles())),
            Map.entry("hashtags", set(signals.hashtags())),
            Map.entry("authors", set(signals.authors())),
            Map.entry("friendPosts", set(signals.friendPosts())));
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

  /** Painless tra khoá của map nhanh hơn dò danh sách. */
  private static JsonData set(Collection<?> values) {
    return JsonData.of(
        values.stream().collect(Collectors.toMap(Object::toString, it -> true)));
  }
}
