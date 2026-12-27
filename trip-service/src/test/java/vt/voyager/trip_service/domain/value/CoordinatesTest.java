package vt.voyager.trip_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** ADR-031: dưới 10 m là cùng chỗ. */
class CoordinatesTest {
  @Test
  void distanceAndNearness() {
    var a = new Coordinates(21.0, 105.0);
    // 1 độ vĩ ≈ 111 195 m; 9 m và 11 m về phía bắc.
    var nine = new Coordinates(21.0 + 9 / 111_195.0, 105.0);
    var eleven = new Coordinates(21.0 + 11 / 111_195.0, 105.0);
    assertThat(a.distanceMeters(nine)).isBetween(8.9, 9.1);
    assertThat(a.near(nine)).isTrue();
    assertThat(a.near(eleven)).isFalse();
  }
}
