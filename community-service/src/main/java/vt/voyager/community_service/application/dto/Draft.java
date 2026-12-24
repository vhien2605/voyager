package vt.voyager.community_service.application.dto;

import java.util.UUID;
import vt.voyager.community_service.domain.value.MessageText;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Tin đã qua mọi phép kiểm cần gọi ra ngoài, chờ ghi. {@code replyToSeq} chưa kiểm: chỉ kiểm khi đã
 * khoá cuộc trò chuyện.
 */
public record Draft(
    UUID conversationId,
    UserId sender,
    UUID clientMessageId,
    MessageText text,
    Long replyToSeq) {}
