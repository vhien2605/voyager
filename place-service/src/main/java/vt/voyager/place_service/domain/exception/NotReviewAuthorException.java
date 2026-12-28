package vt.voyager.place_service.domain.exception;

public class NotReviewAuthorException extends RuntimeException {
  public NotReviewAuthorException() {
    super("Bạn chỉ sửa, xoá được đánh giá của mình");
  }
}
