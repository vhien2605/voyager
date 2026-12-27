package vt.voyager.place_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProvinceTest {

  private static Province named(String label) {
    return new Province(ProvinceCode.parse("DA_NANG"), label, null);
  }

  @Test
  void shortNameDropsTheAdministrativePrefix() {
    assertThat(named("Thành phố Đà Nẵng").shortName()).isEqualTo("Đà Nẵng");
    assertThat(named("Tỉnh Tuyên Quang").shortName()).isEqualTo("Tuyên Quang");
  }

  @Test
  void shortNameKeepsALabelWithoutPrefix() {
    assertThat(named("Đà Nẵng").shortName()).isEqualTo("Đà Nẵng");
    // Chỉ bỏ tiền tố đứng đầu, kèm khoảng trắng.
    assertThat(named("Tỉnh").shortName()).isEqualTo("Tỉnh");
  }
}
