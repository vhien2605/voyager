package vt.voyager.community_service.application.dto;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Tin đã qua mọi phép kiểm cần gọi ra ngoài, chờ ghi. {@code replyToSeq} và quyền dùng các file
 * chưa kiểm: chỉ kiểm khi đã khoá cuộc trò chuyện.
 */
public record Draft(
    UUID conversationId,
    UserId sender,
    UUID clientMessageId,
    String text,
    Long replyToSeq,
    List<UUID> attachmentIds,
    boolean video,
    UUID sharedPostId) {}
