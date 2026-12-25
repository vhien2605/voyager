package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record PostPageResponse(List<PostResponse> items, String nextCursor) {}
