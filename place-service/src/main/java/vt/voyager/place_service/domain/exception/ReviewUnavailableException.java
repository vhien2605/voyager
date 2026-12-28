package vt.voyager.place_service.domain.exception;

public class ReviewUnavailableException extends RuntimeException {
  public ReviewUnavailableException() {
    super("Đánh giá này không còn");
  }
}
