package vt.voyager.recommend_service.adapter.inbound.facade;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.SearchHashtagsRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.TrendingHashtagsRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.HashtagsResponse;
import vt.voyager.recommend_service.application.dto.TagCount;
import vt.voyager.recommend_service.application.port.inbound.HashtagPort;

@Component
@RequiredArgsConstructor
public class HashtagFacade {
  private final HashtagPort hashtags;

  public HashtagsResponse suggest(SearchHashtagsRequest request) {
    return response(
        hashtags.suggest(request.prefix(), request.excludedTags(), request.size()));
  }

  public HashtagsResponse trending(TrendingHashtagsRequest request) {
    return response(
        hashtags.trending(request.excludedTags(), request.minPeople(), request.size()));
  }

  public void sync() {
    hashtags.sync();
  }

  private static HashtagsResponse response(List<TagCount> found) {
    return new HashtagsResponse(
        found.stream().map(it -> new HashtagsResponse.Item(it.tag(), it.people())).toList());
  }
}
