package vt.voyager.community_service.domain.value;

import java.util.List;

/** Bản sửa chờ vào chỉ mục: chữ (có mã nhắc tên), mức xem, file theo thứ tự, người được nhắc. */
public record Draft(
    String text,
    PostVisibility visibility,
    List<AttachmentId> attachmentIds,
    List<Mention> mentions) {

  /** Cùng bản sửa, mức xem không rộng hơn {@code limit}. */
  public Draft within(PostVisibility limit) {
    return limit.narrowerThan(visibility) ? new Draft(text, limit, attachmentIds, mentions) : this;
  }
}
