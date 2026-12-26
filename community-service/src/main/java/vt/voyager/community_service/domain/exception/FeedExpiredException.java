package vt.voyager.community_service.domain.exception;

/** Lần mở bảng tin không còn: quá 30 phút, đã bị lần mở mới đẩy ra, hoặc không phải của người hỏi. */
public class FeedExpiredException extends RuntimeException {
  public FeedExpiredException() {
    super("Bảng tin đã cũ, hãy tải lại");
  }
}
