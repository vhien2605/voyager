package vt.voyager.trip_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.trip_service.domain.value.TripAction.*;
import static vt.voyager.trip_service.domain.value.TripRole.*;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** TC-008 (unit): ma trận RULE-02, viết tay từ 02-prd. */
class TripPolicyTest {
  private static final Map<TripAction, Set<TripRole>> MATRIX =
      Map.of(
          VIEW, Set.of(OWNER, EDITOR, VIEWER),
          EDIT, Set.of(OWNER, EDITOR),
          MANAGE_MEMBERS, Set.of(OWNER),
          CHANGE_STATUS, Set.of(OWNER),
          DELETE, Set.of(OWNER),
          LEAVE, Set.of(EDITOR, VIEWER),
          COPY, Set.of(OWNER, EDITOR, VIEWER));

  @Test
  void everyCellMatchesRule02() {
    for (var action : TripAction.values()) {
      for (var role : TripRole.values()) {
        assertThat(TripPolicy.allows(role, action))
            .as(role + " " + action)
            .isEqualTo(MATRIX.get(action).contains(role));
      }
    }
  }
}
