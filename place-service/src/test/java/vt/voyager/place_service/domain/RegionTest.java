package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.Region;

/** ADR-009: trường area chuyển tiếp = Destination nếu có, ngược lại Province. */
class RegionTest {

  @Test
  void legacyAreaPrefersTheDestination() {
    var hoiAn = new Region("DA_NANG", "Thành phố Đà Nẵng", "HOI_AN", "Hội An");
    assertThat(hoiAn.hasDestination()).isTrue();
    assertThat(hoiAn.legacyArea()).isEqualTo("HOI_AN");
    var daNang = new Region("DA_NANG", "Thành phố Đà Nẵng", null, null);
    assertThat(daNang.hasDestination()).isFalse();
    assertThat(daNang.legacyArea()).isEqualTo("DA_NANG");
  }

  @Test
  void destinationNeedsBothCodeAndLabel() {
    assertThatThrownBy(() -> new Region("DA_NANG", "Thành phố Đà Nẵng", "HOI_AN", null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Region("DA_NANG", "Thành phố Đà Nẵng", null, "Hội An"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
