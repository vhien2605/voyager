package vt.voyager.place_service.domain.value;

import java.util.Objects;

/**
 * Vùng của một Place: đúng một Province và tối đa một Destination thuộc Province đó (RULE-13).
 * {@code destinationCode} và {@code destinationLabel} cùng {@code null} hoặc cùng có giá trị.
 */
public record Region(
    String provinceCode, String provinceLabel, String destinationCode, String destinationLabel) {
  public Region {
    Objects.requireNonNull(provinceCode);
    Objects.requireNonNull(provinceLabel);
    if ((destinationCode == null) != (destinationLabel == null)) {
      throw new IllegalArgumentException("Destination cần cả mã và nhãn");
    }
  }

  public boolean hasDestination() {
    return destinationCode != null;
  }

  /** Giá trị của trường {@code area} chuyển tiếp (ADR-009): Destination nếu có, ngược lại Province. */
  public String legacyArea() {
    return hasDestination() ? destinationCode : provinceCode;
  }
}
