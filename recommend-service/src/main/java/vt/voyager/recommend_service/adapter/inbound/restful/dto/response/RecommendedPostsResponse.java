package vt.voyager.recommend_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

public record RecommendedPostsResponse(List<UUID> postIds) {}
