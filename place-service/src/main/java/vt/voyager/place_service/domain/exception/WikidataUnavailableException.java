package vt.voyager.place_service.domain.exception;

/** WDQS lỗi khác 429/503, timeout hoặc trả dữ liệu không đọc được: tính một lượt (ADR-016). */
public class WikidataUnavailableException extends RuntimeException {
  public WikidataUnavailableException(String message) {
    super(message);
  }

  public WikidataUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
