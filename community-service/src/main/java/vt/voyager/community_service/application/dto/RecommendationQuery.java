package vt.voyager.community_service.application.dto;

import java.util.List;
import java.util.UUID;

/** Câu hỏi đề xuất gửi recommend-service; tên trường là tên trong hợp đồng. */
public record RecommendationQuery(
    List<String> interests,
    List<String> styles,
    List<String> hashtags,
    List<UUID> authors,
    List<UUID> friendPosts,
    List<UUID> excludedAuthorIds,
    List<UUID> excludedPostIds,
    int size) {}
