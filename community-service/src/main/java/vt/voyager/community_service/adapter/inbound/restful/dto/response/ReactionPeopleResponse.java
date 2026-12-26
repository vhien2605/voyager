package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.Map;

public record ReactionPeopleResponse(
    int total, Map<String, Integer> counts, List<Item> items, String nextCursor) {

  public record Item(MessagePageResponse.PersonResponse person, String kind) {}
}
