package vt.voyager.place_service.domain.exception;

public class OwnReviewException extends RuntimeException {
  public OwnReviewException() {
    super("Không bấm được cho đánh giá của chính mình");
  }
}
