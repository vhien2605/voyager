package vt.voyager.recommend_service.domain.exception;

/** Elasticsearch không trả lời kịp, hoặc chỉ mục đang được dựng lại. */
public class SearchUnavailableException extends RuntimeException {
  public SearchUnavailableException(Throwable cause) {
    super("Tìm kiếm tạm dừng", cause);
  }

  public SearchUnavailableException() {
    super("Tìm kiếm tạm dừng");
  }
}
