package vt.voyager.place_service.domain.exception;

/** Đầu vào sai định dạng hoặc ngoài giới hạn; {@link #code()} là mã lỗi trả cho client. */
public class InvalidPlaceInputException extends RuntimeException {
  private final String code;

  public InvalidPlaceInputException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
