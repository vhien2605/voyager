package vt.voyager.messaging_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/**
 * {@code replyToSeq} null khi không trả lời tin nào. {@code text} được thiếu khi có file hoặc bài;
 * domain quyết.
 */
public record SendMessageRequest(
    @NotNull UUID clientMessageId,
    String text,
    Long replyToSeq,
    List<UUID> attachmentIds,
    UUID sharedPostId) {}
