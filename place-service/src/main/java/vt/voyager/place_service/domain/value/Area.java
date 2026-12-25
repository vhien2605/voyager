package vt.voyager.place_service.domain.value;

import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;

/** Mã khu vực cũ (deprecated, ADR-009): chỉ còn cho tham số {@code area} và danh sách {@code areas}. */
public enum Area {
  DA_NANG("Đà Nẵng"),
  HOI_AN("Hội An");

  private final String label;

  Area(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }

  /** Chỉ nhận đúng mã, phân biệt chữ hoa (RULE-12). */
  public static Area parse(String code) {
    for (Area area : values()) {
      if (area.name().equals(code)) {
        return area;
      }
    }
    throw new InvalidPlaceInputException("INVALID_FILTER", "Khu vực không hợp lệ");
  }
}
