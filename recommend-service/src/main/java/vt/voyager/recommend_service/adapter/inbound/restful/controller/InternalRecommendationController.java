package vt.voyager.recommend_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.recommend_service.adapter.inbound.facade.RecommendationFacade;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.RecommendPostsRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.RecommendedPostsResponse;

@RestController
@RequiredArgsConstructor
public class InternalRecommendationController {
  private final RecommendationFacade recommendations;

  @PostMapping("/internal/recommendations/posts")
  RecommendedPostsResponse posts(@Valid @RequestBody RecommendPostsRequest request) {
    return recommendations.recommend(request);
  }
}
