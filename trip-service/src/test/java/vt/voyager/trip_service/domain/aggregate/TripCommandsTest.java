package vt.voyager.trip_service.domain.aggregate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.exception.StaleRevisionException;
import vt.voyager.trip_service.domain.value.DestinationKind;
import vt.voyager.trip_service.domain.value.DestinationRef;
import vt.voyager.trip_service.domain.value.TripDetails;
import vt.voyager.trip_service.domain.value.TripMember;
import vt.voyager.trip_service.domain.value.TripRole;
import vt.voyager.trip_service.domain.value.TripStatus;

/** Lệnh sửa trên aggregate Trip: FR-002, FR-004, FR-005, FR-006 (RULE-04…RULE-07, RULE-17). */
class TripCommandsTest {
  private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
  private static final UUID OWNER = UUID.randomUUID();
  private static final TripDetails NO_DATES =
      TripDetails.of("Hà Giang", null, null, null, null, null, null, null);
  private static final TripDetails DATED =
      TripDetails.of(
          "Hà Giang", null, LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 3), null, null, null,
          null);

  private static Trip trip(TripStatus status, TripDetails details) {
    return Trip.restore(
        UUID.randomUUID(),
        details,
        status,
        5,
        List.of(),
        List.of(new TripMember(OWNER, TripRole.OWNER, NOW)),
        OWNER,
        NOW,
        NOW);
  }

  private static String code(Throwable e) {
    return ((RuleViolationException) e).code();
  }

  @Test
  void revisionMustMatch() {
    var t = trip(TripStatus.DRAFT, NO_DATES);
    t.checkRevision(5);
    assertThatThrownBy(() -> t.checkRevision(4))
        .isInstanceOfSatisfying(
            StaleRevisionException.class, e -> assertThat(e.currentRevision()).isEqualTo(5));
  }

  @Test
  void updateReplacesDetailsWhileEditable() {
    var t = trip(TripStatus.PLANNING, NO_DATES);
    t.update(DATED);
    assertThat(t.details()).isEqualTo(DATED);
  }

  @Test
  void finishedTripIsReadOnly() {
    for (var status : List.of(TripStatus.COMPLETED, TripStatus.CANCELLED)) {
      var t = trip(status, NO_DATES);
      assertThatThrownBy(() -> t.update(DATED)).satisfies(e -> assertThat(code(e)).isEqualTo("TRIP_READ_ONLY"));
      assertThatThrownBy(() -> t.replaceDestinations(List.of()))
          .satisfies(e -> assertThat(code(e)).isEqualTo("TRIP_READ_ONLY"));
      assertThat(t.details()).isEqualTo(NO_DATES);
    }
  }

  @Test
  void destinationsAreReplacedInOrderAndChecked() {
    var t = trip(TripStatus.DRAFT, NO_DATES);
    var a = new DestinationRef(DestinationKind.DESTINATION, "HOI_AN", "Hội An");
    var b = new DestinationRef(DestinationKind.PROVINCE, "DA_NANG", "Đà Nẵng");
    t.replaceDestinations(List.of(a, b));
    assertThat(t.destinations()).containsExactly(a, b);
    assertThatThrownBy(() -> t.replaceDestinations(List.of(a, a)))
        .satisfies(e -> assertThat(code(e)).isEqualTo("DUPLICATE_DESTINATION"));
    assertThat(t.destinations()).containsExactly(a, b);
  }

  @Test
  void onlyDraftOrCancelledCanBeDeleted() {
    trip(TripStatus.DRAFT, NO_DATES).requireDeletable();
    trip(TripStatus.CANCELLED, NO_DATES).requireDeletable();
    for (var status :
        List.of(TripStatus.PLANNING, TripStatus.CONFIRMED, TripStatus.IN_PROGRESS, TripStatus.COMPLETED)) {
      assertThatThrownBy(() -> trip(status, NO_DATES).requireDeletable())
          .satisfies(e -> assertThat(code(e)).isEqualTo("NOT_DELETABLE"));
    }
  }

  @Test
  void manualTransitionsFollowTheTable() {
    var t = trip(TripStatus.DRAFT, NO_DATES);
    t.changeStatus(TripStatus.PLANNING, false);
    assertThat(t.status()).isEqualTo(TripStatus.PLANNING);
    t.changeStatus(TripStatus.DRAFT, false);
    assertThat(t.status()).isEqualTo(TripStatus.DRAFT);
    assertThatThrownBy(() -> t.changeStatus(TripStatus.CONFIRMED, true))
        .satisfies(e -> assertThat(code(e)).isEqualTo("INVALID_TRANSITION"));
    assertThat(t.status()).isEqualTo(TripStatus.DRAFT);
    t.changeStatus(TripStatus.CANCELLED, false);
    assertThatThrownBy(() -> t.changeStatus(TripStatus.CANCELLED, false))
        .satisfies(e -> assertThat(code(e)).isEqualTo("INVALID_TRANSITION"));
  }

  @Test
  void confirmingNeedsDatesAndAScheduledActivity() {
    var bare = trip(TripStatus.PLANNING, NO_DATES);
    assertThatThrownBy(() -> bare.changeStatus(TripStatus.CONFIRMED, false))
        .isInstanceOfSatisfying(
            RuleViolationException.class,
            e -> {
              assertThat(e.code()).isEqualTo("CONFIRM_REQUIREMENTS");
              assertThat(e.kind()).isEqualTo(RuleViolationException.Kind.CONFLICT);
              assertThat(e.details())
                  .isEqualTo(Map.of("missing", List.of("DATES", "SCHEDULED_ACTIVITY")));
            });
    var dated = trip(TripStatus.PLANNING, DATED);
    assertThatThrownBy(() -> dated.changeStatus(TripStatus.CONFIRMED, false))
        .isInstanceOfSatisfying(
            RuleViolationException.class,
            e -> assertThat(e.details()).isEqualTo(Map.of("missing", List.of("SCHEDULED_ACTIVITY"))));
    assertThatThrownBy(() -> trip(TripStatus.PLANNING, NO_DATES).changeStatus(TripStatus.CONFIRMED, true))
        .isInstanceOfSatisfying(
            RuleViolationException.class,
            e -> assertThat(e.details()).isEqualTo(Map.of("missing", List.of("DATES"))));
    dated.changeStatus(TripStatus.CONFIRMED, true);
    assertThat(dated.status()).isEqualTo(TripStatus.CONFIRMED);
  }
}
