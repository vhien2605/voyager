package vt.voyager.messaging_service.application.dto;


/** Một file trong danh sách xem lại; {@code position} chỉ để làm con trỏ trang. */
public record GalleryItem(long seq, int position, AttachmentView attachment) {}
