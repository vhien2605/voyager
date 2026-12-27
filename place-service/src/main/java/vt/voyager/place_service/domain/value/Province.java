package vt.voyager.place_service.domain.value;

import java.util.Objects;

/** Đơn vị cấp tỉnh; {@code label} là tên chính thức đầy đủ, ví dụ "Thành phố Đà Nẵng". */
public record Province(ProvinceCode code, String label, Long osmRelationId) {
  public Province {
    Objects.requireNonNull(code);
    Objects.requireNonNull(label);
  }

  /** Tên không có tiền tố hành chính, ví dụ "Đà Nẵng"; dùng cho ô chọn điểm đến của Trip. */
  public String shortName() {
    for (String prefix : PREFIXES) {
      if (label.startsWith(prefix)) {
        return label.substring(prefix.length());
      }
    }
    return label;
  }

  private static final String[] PREFIXES = {"Thành phố ", "Tỉnh "};
}
