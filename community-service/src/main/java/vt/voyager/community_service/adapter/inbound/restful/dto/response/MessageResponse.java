package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code clientMessageId} chỉ có ở tin của chính người gọi. */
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
    SystemResponse system) {

  public record QuoteResponse(
      long seq, UUID senderId, String text, boolean recalled, String attachment) {}
}
