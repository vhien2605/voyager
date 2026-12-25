package vt.voyager.community_service.domain.value;

/** Một file trong danh sách xem lại; {@code position} chỉ để làm con trỏ trang. */
public record GalleryItem(long seq, int position, Attachment attachment) {}
