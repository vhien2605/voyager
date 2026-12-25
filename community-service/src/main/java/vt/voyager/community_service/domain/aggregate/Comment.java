package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;

/** Một bình luận. {@code rootId} trống là bình luận gốc; câu trả lời luôn trỏ thẳng tới gốc. */
public record Comment(
    UUID id,
    UUID postId,
    UUID rootId,
    UserId authorId,
    UUID clientCommentId,
    String text,
    long version,
    Instant createdAt,
    Instant editedAt,
    int replyCount,
    ReactionCounts reactions) {}
