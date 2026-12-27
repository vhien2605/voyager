package vt.voyager.trip_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.aggregate.Activity;
import vt.voyager.trip_service.domain.aggregate.Itinerary;
import vt.voyager.trip_service.domain.exception.RuleViolationException;

/** TC-015 phía domain: chụp lịch trình và khôi phục từ bản chụp (FR-014, RULE-13). */
class ItinerarySnapshotTest {
  private static final List<DestinationRef> HOI_AN =
      List.of(new DestinationRef(DestinationKind.DESTINATION, "HOI_AN", "Hội An"));
  private static final PlaceSnapshot BRIDGE =
      new PlaceSnapshot(
          UUID.randomUUID(),
          "Chùa Cầu",
          List.of("CULTURE"),
          15.877,
          108.326,
          null,
          90,
          null,
          false,
          Instant.parse("2027-01-01T00:00:00Z"));

  private static LocalTime t(String hhmm) {
    return LocalTime.parse(hhmm);
  }

  /** Ngày 1 [Chùa Cầu 08:00–09:30, B]; ngày 5 [E 10:00–11:00]; Unscheduled [C]. */
  private static Itinerary sample() {
    var itinerary = Itinerary.restore(UUID.randomUUID(), List.of());
    itinerary.add(
        UUID.randomUUID(),
        ActivityKind.PLACE,
        null,
        BRIDGE,
        1,
        t("08:00"),
        t("09:30"),
        "vé",
        5);
    itinerary.add(UUID.randomUUID(), ActivityKind.CUSTOM, "B", null, 1, null, null, null, 5);
    itinerary.add(
        UUID.randomUUID(), ActivityKind.CUSTOM, "E", null, 5, t("10:00"), t("11:00"), null, 5);
    itinerary.add(UUID.randomUUID(), ActivityKind.CUSTOM, "C", null, null, null, null, null, 5);
    return itinerary;
  }

  private static List<String> titles(Itinerary itinerary, Integer day) {
    return itinerary.group(day).stream().map(Activity::displayTitle).toList();
  }

  @Test
  void snapshotKeepsDestinationsActivitiesAndPlaceSnapshots() {
    var snapshot = sample().snapshot(HOI_AN);

    assertThat(snapshot.schemaVersion()).isEqualTo(1);
    assertThat(snapshot.destinations()).isEqualTo(HOI_AN);
    assertThat(snapshot.activityCount()).isEqualTo(4);
    var first = snapshot.activities().getFirst();
    assertThat(first.kind()).isEqualTo(ActivityKind.PLACE);
    assertThat(first.place()).isEqualTo(BRIDGE);
    assertThat(first.dayIndex()).isEqualTo(1);
    assertThat(first.position()).isZero();
    assertThat(first.startTime()).isEqualTo(t("08:00"));
    assertThat(first.endTime()).isEqualTo(t("09:30"));
    assertThat(first.note()).isEqualTo("vé");
    assertThat(snapshot.activities())
        .extracting(ItinerarySnapshot.Entry::dayIndex)
        .containsExactly(1, 1, 5, null);
  }

  @Test
  void restoreReplacesEveryActivityWithNewIdsAndTheSameContent() {
    var original = sample();
    var snapshot = original.snapshot(HOI_AN);
    var current = Itinerary.restore(original.tripId(), List.of());
    current.add(UUID.randomUUID(), ActivityKind.CUSTOM, "X", null, 2, null, null, null, 5);

    current.restoreFrom(snapshot, 5);

    assertThat(titles(current, 1)).containsExactly("Chùa Cầu", "B");
    assertThat(titles(current, 2)).isEmpty();
    assertThat(titles(current, 5)).containsExactly("E");
    assertThat(titles(current, null)).containsExactly("C");
    var bridge = current.group(1).getFirst();
    assertThat(bridge.place()).isEqualTo(BRIDGE);
    assertThat(bridge.startTime()).isEqualTo(t("08:00"));
    assertThat(bridge.note()).isEqualTo("vé");
    var oldIds = original.activities().stream().map(Activity::id).toList();
    assertThat(current.activities()).extracting(Activity::id).doesNotContainAnyElementsOf(oldIds);
  }

  @Test
  void daysBeyondTheTripGoToUnscheduledWithoutTimes() {
    var snapshot = sample().snapshot(HOI_AN);
    var current = Itinerary.restore(UUID.randomUUID(), List.of());

    current.restoreFrom(snapshot, 3);

    assertThat(titles(current, null)).containsExactly("C", "E");
    assertThat(current.group(null))
        .allSatisfy(
            a -> {
              assertThat(a.startTime()).isNull();
              assertThat(a.endTime()).isNull();
            });
    assertThat(current.group(null)).extracting(Activity::position).containsExactly(0, 1);
  }

  @Test
  void unknownSchemaVersionIsRefused() {
    var unsupported = ItinerarySnapshot.unsupported(2);
    var itinerary = sample();

    assertThatThrownBy(unsupported::requireSupported)
        .isInstanceOfSatisfying(
            RuleViolationException.class,
            e -> {
              assertThat(e.kind()).isEqualTo(RuleViolationException.Kind.CONFLICT);
              assertThat(e.code()).isEqualTo("VERSION_UNSUPPORTED");
            });
    assertThatThrownBy(() -> itinerary.restoreFrom(unsupported, 5))
        .isInstanceOf(RuleViolationException.class);
    assertThat(itinerary.size()).isEqualTo(4);
    sample().snapshot(HOI_AN).requireSupported();
  }
}
