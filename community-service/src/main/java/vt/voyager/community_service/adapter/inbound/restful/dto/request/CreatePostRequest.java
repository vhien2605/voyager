package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import java.util.List;
import java.util.UUID;

/** Không kiểm ở đây: lần gửi lặp phải được trả lời trước mọi phép kiểm. */
public record CreatePostRequest(
    UUID clientPostId,
    String text,
    String visibility,
    UUID sharedPostId,
    List<UUID> attachmentIds,
    List<Mention> mentions) {

  public record Mention(int number, UUID userId) {}
}
