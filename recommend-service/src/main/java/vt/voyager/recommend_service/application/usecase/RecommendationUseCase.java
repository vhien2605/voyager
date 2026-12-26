package vt.voyager.recommend_service.application.usecase;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.RecommendationQuery;
import vt.voyager.recommend_service.application.port.inbound.RecommendationPort;
import vt.voyager.recommend_service.application.port.outbound.RankerPort;
import vt.voyager.recommend_service.domain.value.Recommendation;
import vt.voyager.recommend_service.domain.value.Signals;

public class RecommendationUseCase implements RecommendationPort {
  private final RankerPort ranker;

  public RecommendationUseCase(RankerPort ranker) {
    this.ranker = ranker;
  }

  @Override
  public List<UUID> recommend(RecommendationQuery query) {
    var signals =
        Signals.of(
            query.interests(),
            query.styles(),
            query.hashtags(),
            query.authors(),
            query.friendPosts());
    var ranked =
        ranker.rank(signals, query.excludedAuthorIds(), query.excludedPostIds(), query.size());
    return Recommendation.mix(ranked.fitting(), ranked.popular(), query.size()).postIds();
  }
}
