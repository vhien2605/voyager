package vt.voyager.community_service.domain.value;

/**
 * Trích dẫn, đọc lại từ tin gốc ở mỗi lần trả dữ liệu, không lưu bản sao. {@code attachment} là
 * loại của file đầu, null khi tin gốc không có file. {@code post}: tin gốc mang một bài.
 */
public record Quote(
    long seq,
    UserId senderId,
    String text,
    boolean recalled,
    AttachmentKind attachment,
    boolean post) {
  /** Số điểm mã đầu của tin gốc được trích. */
  public static final int MAX_CHARS = 100;
}
