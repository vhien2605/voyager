package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/** Chữ do domain kiểm; {@code attachmentId} là một ảnh đã xin tải ở {@code /api/posts/attachments}. */
public record CreateCommentRequest(
    @NotNull UUID clientCommentId,
    UUID replyToId,
    String text,
    UUID attachmentId,
    List<CreatePostRequest.Mention> mentions) {}
