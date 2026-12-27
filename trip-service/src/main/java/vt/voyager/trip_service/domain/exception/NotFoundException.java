package vt.voyager.trip_service.domain.exception;

/** Đối tượng không có; {@code code} là mã lỗi API (404). */
public class NotFoundException extends RuntimeException {
  private final String code;

  public NotFoundException(String code) {
    super(code);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
