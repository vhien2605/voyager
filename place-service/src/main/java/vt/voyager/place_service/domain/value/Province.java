package vt.voyager.place_service.domain.value;

import java.util.Objects;

/** Đơn vị cấp tỉnh; {@code label} là tên chính thức đầy đủ, ví dụ "Thành phố Đà Nẵng". */
public record Province(ProvinceCode code, String label, Long osmRelationId) {
  public Province {
    Objects.requireNonNull(code);
    Objects.requireNonNull(label);
  }
}
