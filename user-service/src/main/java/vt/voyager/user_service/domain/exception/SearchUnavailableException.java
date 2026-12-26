package vt.voyager.user_service.domain.exception;

/** recommend-service không trả lời và đường dự phòng đã hết chỗ. */
public class SearchUnavailableException extends RuntimeException {
  public SearchUnavailableException() {
    super("Tìm kiếm tạm dừng, hãy thử lại");
  }
}
