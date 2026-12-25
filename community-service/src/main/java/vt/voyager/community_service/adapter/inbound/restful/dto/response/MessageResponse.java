package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * {@code clientMessageId} chỉ có ở tin của chính người gọi. {@code sharedPostId}: bài tin mang, thẻ lấy
 * riêng qua API thẻ bài.
 */
public record MessageResponse(
    long seq,
    UUID senderId,
    String kind,
    String text,
    Instant sentAt,
    @JsonInclude(JsonInclude.Include.NON_NULL) UUID clientMessageId,
    QuoteResponse replyTo,
    boolean recalled,
    List<AttachmentResponse> attachments,
    SystemResponse system,
    UUID sharedPostId) {

  public record QuoteResponse(
      long seq, UUID senderId, String text, boolean recalled, String attachment) {}
}
