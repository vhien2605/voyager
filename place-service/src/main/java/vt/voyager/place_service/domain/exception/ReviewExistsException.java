package vt.voyager.place_service.domain.exception;

public class ReviewExistsException extends RuntimeException {
  public ReviewExistsException() {
    super("Bạn đã đánh giá địa điểm này");
  }
}
