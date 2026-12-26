package vt.voyager.place_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * TC-012: Place ID v5 (RFC 9562, SHA-1). Vector mong đợi được tính độc lập bằng {@code uuid.uuid5}
 * của Python ngày 2026-12-26.
 */
class PlaceIdV5Test {

  @Test
  void matchesTheRfcExampleForTheDnsNamespace() {
    var dns = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8");
    assertThat(PlaceIdV5.uuidV5(dns, "python.org"))
        .isEqualTo(UUID.fromString("886313e1-3b8a-5372-9b90-0c9aee199e5d"));
  }

  @Test
  void osmRefsMapToStableVoyagerIds() {
    assertThat(PlaceIdV5.of(OsmRef.parse("node/9000000005")).value())
        .isEqualTo(UUID.fromString("b82c8786-8cb1-55e9-a471-942f0a5d9f85"));
    assertThat(PlaceIdV5.of(OsmRef.parse("way/694831926")).value())
        .isEqualTo(UUID.fromString("a45292a4-f0c9-5115-b801-c86983a6b6d7"));
    assertThat(PlaceIdV5.of(new OsmRef(OsmRef.Type.NODE, 1)).value().version()).isEqualTo(5);
  }

  @Test
  void osmRefParsesAndPrints() {
    assertThat(OsmRef.parse("relation/5")).isEqualTo(new OsmRef(OsmRef.Type.RELATION, 5));
    assertThat(new OsmRef(OsmRef.Type.WAY, 4)).hasToString("way/4");
    assertThat(OsmRef.Type.NODE.prefix()).isEqualTo("node");
    for (String bad : new String[] {"node/x", "node", "/1", "area/1", "node/0", "node/-1"}) {
      assertThatThrownBy(() -> OsmRef.parse(bad)).isInstanceOf(IllegalArgumentException.class);
    }
  }
}
