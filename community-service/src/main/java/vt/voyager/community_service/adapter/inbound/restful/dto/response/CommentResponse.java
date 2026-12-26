package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Một bình luận theo hợp đồng với trình duyệt: trường nào cũng luôn có mặt. */
public record CommentResponse(
    UUID id,
    UUID postId,
    UUID rootId,
    MessagePageResponse.PersonResponse author,
    String text,
    Instant createdAt,
    Instant editedAt,
    long version,
    int replyCount,
    PostResponse.Reactions reactions,
    PostResponse.File attachment,
    List<PostResponse.Mention> mentions) {}
