package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Một bài viết. {@code broken}: bài không có chữ mà mọi file đều hỏng, chỉ người đăng thấy.
 */
public record Post(
    UUID id,
    UserId authorId,
    UUID clientPostId,
    String text,
    PostVisibility visibility,
    UUID sharedPostId,
    boolean commentsOpen,
    boolean broken,
    long version,
    Instant createdAt,
    Instant editedAt,
    ReactionCounts reactions,
    int commentCount,
    int shareCount) {}
