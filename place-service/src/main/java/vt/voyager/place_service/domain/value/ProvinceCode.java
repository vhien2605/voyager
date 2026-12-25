package vt.voyager.place_service.domain.value;

import java.util.Objects;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;

/** Mã Province, ví dụ {@code DA_NANG} (RULE-11). Mã đúng định dạng vẫn có thể không tồn tại. */
public record ProvinceCode(String value) {
  static final String FORMAT = "^[A-Z][A-Z_]{1,29}$";

  public ProvinceCode {
    Objects.requireNonNull(value);
    if (!value.matches(FORMAT)) {
      throw new InvalidPlaceInputException("INVALID_FILTER", "Mã tỉnh không hợp lệ");
    }
  }

  public static ProvinceCode parse(String raw) {
    return new ProvinceCode(raw);
  }

  @Override
  public String toString() {
    return value;
  }
}
