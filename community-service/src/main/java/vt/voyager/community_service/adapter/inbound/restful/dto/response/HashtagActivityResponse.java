package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record HashtagActivityResponse(List<Item> items, String next) {
  public record Item(String tag, long people, double score) {}
}
