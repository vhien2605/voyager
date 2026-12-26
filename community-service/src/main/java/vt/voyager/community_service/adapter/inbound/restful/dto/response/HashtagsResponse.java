package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record HashtagsResponse(List<Item> items) {
  public record Item(String tag, long people) {}
}
