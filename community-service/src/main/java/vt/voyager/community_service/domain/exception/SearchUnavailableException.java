package vt.voyager.community_service.domain.exception;

/** recommend-service không trả lời được. */
public class SearchUnavailableException extends RuntimeException {
  public SearchUnavailableException(Throwable cause) {
    super("Chưa tìm được, hãy thử lại", cause);
  }
}
