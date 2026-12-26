package vt.voyager.recommend_service.adapter.inbound.facade;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.RecommendPostsRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.RecommendedPostsResponse;
import vt.voyager.recommend_service.application.dto.RecommendationQuery;
import vt.voyager.recommend_service.application.port.inbound.RecommendationPort;

@Component
@RequiredArgsConstructor
public class RecommendationFacade {
  private final RecommendationPort recommendations;

  public RecommendedPostsResponse recommend(RecommendPostsRequest request) {
    return new RecommendedPostsResponse(
        recommendations.recommend(
            new RecommendationQuery(
                request.interests(),
                request.styles(),
                request.hashtags(),
                request.authors(),
                request.friendPosts(),
                request.excludedAuthorIds(),
                request.excludedPostIds(),
                request.size())));
  }
}
