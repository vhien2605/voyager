package vt.voyager.trip_service.domain.aggregate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.exception.ForbiddenException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.exception.TripNotFoundException;
import vt.voyager.trip_service.domain.value.DestinationKind;
import vt.voyager.trip_service.domain.value.DestinationRef;
import vt.voyager.trip_service.domain.value.TripAction;
import vt.voyager.trip_service.domain.value.TripDetails;
import vt.voyager.trip_service.domain.value.TripMember;
import vt.voyager.trip_service.domain.value.TripRole;
import vt.voyager.trip_service.domain.value.TripStatus;

/** Invariant của aggregate Trip: một OWNER, điểm đến (RULE-16, RULE-19), quyền (RULE-02, RULE-05). */
class TripTest {
  private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
  private static final TripDetails DETAILS =
      TripDetails.of("Hà Giang", null, null, null, null, null, null, null);

  private static DestinationRef province(String code) {
    return new DestinationRef(DestinationKind.PROVINCE, code, code);
  }

  @Test
  void createdTripIsDraftWithOneOwner() {
    var owner = UUID.randomUUID();
    var trip = Trip.create(UUID.randomUUID(), owner, DETAILS, List.of(province("A")), NOW);
    assertThat(trip.status()).isEqualTo(TripStatus.DRAFT);
    assertThat(trip.revision()).isEqualTo(1);
    assertThat(trip.members()).containsExactly(new TripMember(owner, TripRole.OWNER, NOW));
    assertThat(trip.createdBy()).isEqualTo(owner);
    assertThat(trip.createdAt()).isEqualTo(NOW);
    assertThat(trip.updatedAt()).isEqualTo(NOW);
    assertThat(trip.roleOf(owner)).hasValue(TripRole.OWNER);
    assertThat(trip.roleOf(UUID.randomUUID())).isEmpty();
  }

  @Test
  void destinationLimitAndDuplicates() {
    var twenty = new ArrayList<DestinationRef>();
    for (int i = 0; i < 20; i++) {
      twenty.add(province("P" + i));
    }
    Trip.checkDestinations(twenty);
    var twentyOne = new ArrayList<>(twenty);
    twentyOne.add(province("P20"));
    assertThatThrownBy(() -> Trip.checkDestinations(twentyOne))
        .isInstanceOf(RuleViolationException.class)
        .hasMessage("LIMIT_EXCEEDED");
    var same =
        List.of(province("DA_NANG"), new DestinationRef(DestinationKind.PROVINCE, "DA_NANG", "x"));
    assertThatThrownBy(() -> Trip.checkDestinations(same)).hasMessage("DUPLICATE_DESTINATION");
    // Cùng mã nhưng khác loại thì không trùng.
    Trip.checkDestinations(
        List.of(province("X"), new DestinationRef(DestinationKind.DESTINATION, "X", "X")));
  }

  @Test
  void requireChecksMembershipThenRole() {
    var owner = UUID.randomUUID();
    var viewer = UUID.randomUUID();
    var trip =
        Trip.restore(
            UUID.randomUUID(),
            DETAILS,
            TripStatus.PLANNING,
            4,
            List.of(),
            List.of(
                new TripMember(owner, TripRole.OWNER, NOW),
                new TripMember(viewer, TripRole.VIEWER, NOW)),
            owner,
            NOW,
            NOW);
    assertThat(trip.require(viewer, TripAction.VIEW)).isEqualTo(TripRole.VIEWER);
    assertThatThrownBy(() -> trip.require(viewer, TripAction.EDIT))
        .isInstanceOf(ForbiddenException.class);
    assertThatThrownBy(() -> trip.require(UUID.randomUUID(), TripAction.VIEW))
        .isInstanceOf(TripNotFoundException.class);
    trip.requireEditable();
  }

  @Test
  void finalStatesAreReadOnly() {
    for (var status : List.of(TripStatus.COMPLETED, TripStatus.CANCELLED)) {
      var trip =
          Trip.restore(UUID.randomUUID(), DETAILS, status, 2, List.of(), List.of(), null, NOW, NOW);
      assertThatThrownBy(trip::requireEditable)
          .isInstanceOf(RuleViolationException.class)
          .satisfies(
              e -> {
                var v = (RuleViolationException) e;
                assertThat(v.code()).isEqualTo("TRIP_READ_ONLY");
                assertThat(v.kind()).isEqualTo(RuleViolationException.Kind.CONFLICT);
                assertThat(v.details()).isEmpty();
              });
    }
  }
}
