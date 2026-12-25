package vt.voyager.place_service.domain.value;

import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;

/** 7 danh mục cố định, theo thứ tự hiển thị của FR-005. */
public enum PlaceCategory {
  ATTRACTION("Điểm tham quan"),
  RESTAURANT("Nhà hàng"),
  CAFE("Cà phê"),
  BEACH("Biển"),
  CULTURE("Văn hoá"),
  ENTERTAINMENT("Giải trí"),
  HOTEL("Khách sạn");

  private final String label;

  PlaceCategory(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }

  /** Chỉ nhận đúng mã, phân biệt chữ hoa (RULE-11). */
  public static PlaceCategory parse(String code) {
    for (PlaceCategory category : values()) {
      if (category.name().equals(code)) {
        return category;
      }
    }
    throw new InvalidPlaceInputException("INVALID_FILTER", "Danh mục không hợp lệ");
  }
}
