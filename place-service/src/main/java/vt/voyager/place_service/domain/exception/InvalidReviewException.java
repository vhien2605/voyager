package vt.voyager.place_service.domain.exception;

/** Nội dung đánh giá ngoài giới hạn; {@link #field()} là ô bị sai. */
public class InvalidReviewException extends RuntimeException {
  private final String field;

  public InvalidReviewException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
