package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record FeedResponse(
    String section, List<PostResponse> items, String nextCursor, boolean emptyCircle) {}
