package vt.voyager.trip_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlaceSnapshotTest {

  @Test
  void defaultsAndPosition() {
    var bare = new PlaceSnapshot(UUID.randomUUID(), "P", null, null, null, null, null, null, false, null);
    assertThat(bare.categories()).isEmpty();
    assertThat(bare.openingHours().known()).isFalse();
    assertThat(bare.hasPosition()).isFalse();
    var latOnly = new PlaceSnapshot(UUID.randomUUID(), "P", null, 16.0, null, null, null, null, false, null);
    assertThat(latOnly.hasPosition()).isFalse();
    var both = new PlaceSnapshot(UUID.randomUUID(), "P", null, 16.0, 108.0, null, null, null, false, null);
    assertThat(both.hasPosition()).isTrue();
  }
}
