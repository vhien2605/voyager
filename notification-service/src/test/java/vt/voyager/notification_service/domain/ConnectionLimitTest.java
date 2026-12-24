package vt.voyager.notification_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import vt.voyager.notification_service.domain.value.ConnectionLimit;

/** TC-020: mỗi người tối đa 10 kết nối. */
class ConnectionLimitTest {
  @Test
  void theTenthConnectionIsAllowedAndTheEleventhIsNot() {
    assertThat(ConnectionLimit.allows(0)).isTrue();
    assertThat(ConnectionLimit.allows(9)).isTrue();
    assertThat(ConnectionLimit.allows(10)).isFalse();
  }
}
