package vt.voyager.trip_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.trip_service.domain.value.TripStatus.*;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** TC-005 bước 1: bảng chuyển trạng thái của mục 6 (05-srs). */
class TripStatusTest {
  /** Bảy cặp thủ công hợp lệ, viết tay từ mục 6. */
  private static final Set<String> MANUAL =
      Set.of(
          "DRAFT>PLANNING",
          "PLANNING>DRAFT",
          "PLANNING>CONFIRMED",
          "CONFIRMED>PLANNING",
          "DRAFT>CANCELLED",
          "PLANNING>CANCELLED",
          "CONFIRMED>CANCELLED",
          "IN_PROGRESS>CANCELLED");

  @Test
  void manualTransitionsMatchTable() {
    for (var from : TripStatus.values()) {
      for (var to : EnumSet.of(DRAFT, PLANNING, CONFIRMED, CANCELLED)) {
        assertThat(from.canTransition(to)).as(from + ">" + to).isEqualTo(MANUAL.contains(from + ">" + to));
      }
      // Hai trạng thái chỉ job đặt.
      assertThat(from.canTransition(IN_PROGRESS)).isFalse();
      assertThat(from.canTransition(COMPLETED)).isFalse();
    }
  }

  @Test
  void editableAndDeletable() {
    for (var s : TripStatus.values()) {
      assertThat(s.editable()).as(s.name()).isEqualTo(s != COMPLETED && s != CANCELLED);
      assertThat(s.deletable()).as(s.name()).isEqualTo(s == DRAFT || s == CANCELLED);
    }
  }

  @Test
  void tabsGroupStatuses() {
    assertThat(TripTab.ALL.statuses()).containsExactlyInAnyOrder(TripStatus.values());
    assertThat(TripTab.PLANNING.statuses()).containsExactlyInAnyOrder(DRAFT, PLANNING);
    assertThat(TripTab.CONFIRMED.statuses()).containsExactlyInAnyOrder(CONFIRMED, IN_PROGRESS);
    assertThat(TripTab.HISTORY.statuses()).containsExactly(COMPLETED);
    assertThat(TripTab.CANCELLED.statuses()).containsExactly(CANCELLED);
  }
}
