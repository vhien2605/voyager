package vt.voyager.place_service.domain.value;

import java.util.Objects;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;

/** Mã Destination, ví dụ {@code HOI_AN} (RULE-11). */
public record DestinationCode(String value) {
  public DestinationCode {
    Objects.requireNonNull(value);
    if (!value.matches(ProvinceCode.FORMAT)) {
      throw new InvalidPlaceInputException("INVALID_FILTER", "Mã khu du lịch không hợp lệ");
    }
  }

  public static DestinationCode parse(String raw) {
    return new DestinationCode(raw);
  }

  @Override
  public String toString() {
    return value;
  }
}
