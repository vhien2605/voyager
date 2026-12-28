package vt.voyager.place_service.domain.exception;

public class ReviewIdTakenException extends RuntimeException {
  public ReviewIdTakenException() {
    super("Mã đánh giá đã được dùng, hãy thử lại");
  }
}
