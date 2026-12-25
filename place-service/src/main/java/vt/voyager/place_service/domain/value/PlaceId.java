package vt.voyager.place_service.domain.value;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;

/** Place ID: UUID do Voyager cấp, không bao giờ là mã của nhà cung cấp (RULE-09). */
public record PlaceId(UUID value) {
  private static final Pattern CANONICAL =
      Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

  public PlaceId {
    Objects.requireNonNull(value);
  }

  /** Chỉ nhận dạng 8-4-4-4-12, không phân biệt hoa thường (RULE-15, EC-010). */
  public static PlaceId parse(String raw) {
    if (raw == null || !CANONICAL.matcher(raw).matches()) {
      throw new InvalidPlaceInputException("INVALID_PLACE_ID", "Mã địa điểm không hợp lệ");
    }
    return new PlaceId(UUID.fromString(raw));
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
