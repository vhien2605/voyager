package vt.voyager.community_service.domain.value;

/** Trích dẫn, đọc lại từ tin gốc ở mỗi lần trả dữ liệu, không lưu bản sao. */
public record Quote(long seq, UserId senderId, String text, boolean recalled) {
  /** Số điểm mã đầu của tin gốc được trích. */
  public static final int MAX_CHARS = 100;
}
