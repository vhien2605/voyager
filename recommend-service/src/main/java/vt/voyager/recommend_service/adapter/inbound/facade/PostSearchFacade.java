package vt.voyager.recommend_service.adapter.inbound.facade;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.SearchPostsRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.SearchPostsResponse;
import vt.voyager.recommend_service.application.dto.PostHit;
import vt.voyager.recommend_service.application.dto.PostQuery;
import vt.voyager.recommend_service.application.port.inbound.PostSearchPort;

@Component
@RequiredArgsConstructor
public class PostSearchFacade {
  private final PostSearchPort posts;

  public SearchPostsResponse search(SearchPostsRequest request) {
    var last = request.after();
    var after = last == null ? null : new PostHit(last.id(), last.createdAt());
    var found =
        posts.search(
            new PostQuery(
                request.words(),
                request.viewerId(),
                request.friendIds(),
                request.excludedAuthorIds(),
                after,
                request.size()));
    return new SearchPostsResponse(
        found.stream()
            .map(it -> new SearchPostsResponse.Item(it.id(), it.createdAt().toString()))
            .toList());
  }
}
