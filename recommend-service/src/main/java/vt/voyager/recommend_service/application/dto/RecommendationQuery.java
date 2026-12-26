package vt.voyager.recommend_service.application.dto;

import java.util.List;
import java.util.UUID;

public record RecommendationQuery(
    List<String> interests,
    List<String> styles,
    List<String> hashtags,
    List<UUID> authors,
    List<UUID> friendPosts,
    List<UUID> excludedAuthorIds,
    List<UUID> excludedPostIds,
    int size) {}
