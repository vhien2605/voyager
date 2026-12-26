package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record FeedResponse(List<Item> items, String nextCursor, boolean emptyCircle) {

  public record Item(PostResponse post, boolean followable) {}
}
