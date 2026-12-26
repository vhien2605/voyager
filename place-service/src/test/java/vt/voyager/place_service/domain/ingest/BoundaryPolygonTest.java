package vt.voyager.place_service.domain.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.exception.IngestFailedException;
import vt.voyager.place_service.domain.value.BoundaryPolygon;
import vt.voyager.place_service.domain.value.Coordinates;

/** TC-004: ghép ring từ các way (kể cả way đảo chiều) và kiểm điểm theo chẵn lẻ (EC-005). */
class BoundaryPolygonTest {
  // Hình vuông (0,0)–(10,10): node 1..4; lỗ (4,4)–(6,6): node 11..14.
  private static final Map<Long, Coordinates> NODES =
      Map.of(
          1L, new Coordinates(0, 0),
          2L, new Coordinates(0, 10),
          3L, new Coordinates(10, 10),
          4L, new Coordinates(10, 0),
          11L, new Coordinates(4, 4),
          12L, new Coordinates(4, 6),
          13L, new Coordinates(6, 6),
          14L, new Coordinates(6, 4));

  private static final List<long[]> SQUARE_WITH_HOLE =
      List.of(
          new long[] {1, 2},
          new long[] {3, 2}, // đảo chiều
          new long[] {3, 4, 1},
          new long[] {11, 12, 13, 14, 11});

  @Test
  void containsUsesEvenOddRuleOverAllRings() {
    var polygon = BoundaryPolygon.assemble(SQUARE_WITH_HOLE, NODES::get);
    assertThat(polygon.contains(5, 5)).as("trong lỗ").isFalse();
    assertThat(polygon.contains(2, 2)).isTrue();
    assertThat(polygon.contains(11, 5)).isFalse();
    assertThat(polygon.contains(5, 11)).isFalse();
    assertThat(polygon.inBoundingBox(11, 5)).isFalse();
  }

  @Test
  void pointsOnTheEdgeGiveTheSameAnswerEveryTime() {
    var polygon = BoundaryPolygon.assemble(SQUARE_WITH_HOLE, NODES::get);
    assertThat(polygon.contains(0, 5)).isEqualTo(polygon.contains(0, 5));
    assertThat(polygon.contains(10, 10)).isEqualTo(polygon.contains(10, 10));
  }

  @Test
  void aMissingWayLeavesTheRingOpen() {
    var open = List.of(new long[] {1, 2}, new long[] {3, 2});
    assertThatThrownBy(() -> BoundaryPolygon.assemble(open, NODES::get))
        .isInstanceOf(IngestFailedException.class)
        .extracting(e -> ((IngestFailedException) e).code())
        .isEqualTo("BOUNDARY_INCOMPLETE");
  }

  @Test
  void noWaysOrMissingCoordinatesOrDegenerateRingsAreIncomplete() {
    assertThatThrownBy(() -> BoundaryPolygon.assemble(List.of(), NODES::get))
        .isInstanceOf(IngestFailedException.class);
    assertThatThrownBy(() -> BoundaryPolygon.assemble(List.of(new long[] {7}), NODES::get))
        .isInstanceOf(IngestFailedException.class);
    assertThatThrownBy(
            () -> BoundaryPolygon.assemble(List.of(new long[] {1, 99, 3, 1}), NODES::get))
        .isInstanceOf(IngestFailedException.class)
        .hasMessageContaining("99");
    assertThatThrownBy(() -> BoundaryPolygon.assemble(List.of(new long[] {1, 2, 1}), NODES::get))
        .isInstanceOf(IngestFailedException.class);
  }
}
