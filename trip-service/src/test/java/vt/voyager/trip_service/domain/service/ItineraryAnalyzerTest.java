package vt.voyager.trip_service.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.aggregate.Activity;
import vt.voyager.trip_service.domain.aggregate.Itinerary;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.ItineraryWarning;
import vt.voyager.trip_service.domain.value.OpeningHours;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;
import vt.voyager.trip_service.domain.value.RouteSource;
import vt.voyager.trip_service.domain.value.TravelLeg;

/** TC-014, FR-013: cảnh báo theo RULE-11. 2027-03-01 thứ Hai, 03-02 thứ Ba, 03-06 thứ Bảy. */
class ItineraryAnalyzerTest {
  private static final OpeningHours DAILY_7_17 = everyDay("07:00", "17:00");
  private static final OpeningHours CLOSED_MONDAY =
      new OpeningHours(
          true,
          List.of(
              new OpeningHours.Day(1, List.of()),
              new OpeningHours.Day(2, List.of(period("07:00", "17:00")))));
  private static final OpeningHours SATURDAY_NIGHT =
      new OpeningHours(true, List.of(new OpeningHours.Day(6, List.of(period("18:00", "02:00")))));

  private static OpeningHours.Period period(String opens, String closes) {
    return new OpeningHours.Period(LocalTime.parse(opens), LocalTime.parse(closes), false);
  }

  private static OpeningHours everyDay(String opens, String closes) {
    var days = new ArrayList<OpeningHours.Day>();
    for (int d = 1; d <= 7; d++) {
      days.add(new OpeningHours.Day(d, List.of(period(opens, closes))));
    }
    return new OpeningHours(true, days);
  }

  private final List<Activity> activities = new ArrayList<>();

  private Activity place(int day, String start, String end, OpeningHours hours) {
    var snapshot =
        new PlaceSnapshot(
            UUID.randomUUID(), "P", List.of(), 16.0, 108.0, hours, null, null, false, null);
    return add(day, ActivityKind.PLACE, snapshot, start, end);
  }

  private Activity custom(int day, String start, String end) {
    return add(day, ActivityKind.CUSTOM, null, start, end);
  }

  private Activity add(int day, ActivityKind kind, PlaceSnapshot snapshot, String start, String end) {
    long position = activities.stream().filter(a -> a.dayIndex() == day).count();
    var a =
        Activity.restore(
            UUID.randomUUID(),
            kind,
            kind == ActivityKind.CUSTOM ? "Việc" : null,
            snapshot,
            day,
            (int) position,
            start == null ? null : LocalTime.parse(start),
            end == null ? null : LocalTime.parse(end),
            null);
    activities.add(a);
    return a;
  }

  private ItineraryAnalyzer.Result run(LocalDate firstDay, List<TravelLeg> legs) {
    return ItineraryAnalyzer.analyze(Itinerary.restore(UUID.randomUUID(), activities), firstDay, legs);
  }

  private static List<String> codes(ItineraryAnalyzer.Result r, Activity a) {
    return r.warningsOf(a.id()).stream().map(ItineraryWarning::code).toList();
  }

  private static final LocalDate TUESDAY = LocalDate.of(2027, 3, 2);

  @Test
  void overlappingActivitiesAreBothFlagged() {
    var a = custom(1, "08:00", "10:00");
    var b = custom(1, "09:30", "11:00");
    var c = custom(1, "11:00", "12:00");
    var r = run(TUESDAY, List.of());
    assertThat(codes(r, a)).containsExactly("OVERLAP");
    assertThat(codes(r, b)).containsExactly("OVERLAP");
    assertThat(codes(r, c)).isEmpty();
    assertThat(r.warningCount(1)).isEqualTo(2);
  }

  @Test
  void touchingActivitiesDoNotOverlap() {
    var a = custom(1, "08:00", "09:00");
    var b = custom(1, "09:00", "10:00");
    var r = run(TUESDAY, List.of());
    assertThat(codes(r, a)).isEmpty();
    assertThat(codes(r, b)).isEmpty();
  }

  @Test
  void tooLittleTimeToTravelFlagsTheSecondActivity() {
    var a = place(1, "08:00", "09:30", OpeningHours.unknown());
    var b = place(1, "10:00", "11:00", OpeningHours.unknown());
    var leg = new TravelLeg(a.id(), b.id(), 2220, 31400, "", RouteSource.OSRM);
    var r = run(TUESDAY, List.of(leg));
    assertThat(r.warningsOf(b.id())).containsExactly(ItineraryWarning.travelTime(37));
    assertThat(codes(r, a)).isEmpty();
  }

  @Test
  void enoughTimeToTravelIsFine() {
    var a = place(1, "08:00", "09:30", OpeningHours.unknown());
    var b = place(1, "10:07", "11:00", OpeningHours.unknown());
    var leg = new TravelLeg(a.id(), b.id(), 2220, 31400, "", RouteSource.OSRM);
    assertThat(codes(run(TUESDAY, List.of(leg)), b)).isEmpty();
  }

  @Test
  void visitOutsideOpeningHoursMayBeClosed() {
    var late = place(1, "16:00", "18:00", DAILY_7_17);
    var morning = place(1, "08:00", "10:00", DAILY_7_17);
    var r = run(TUESDAY, List.of());
    assertThat(r.warningsOf(late.id())).containsExactly(ItineraryWarning.maybeClosed("07:00–17:00"));
    assertThat(codes(r, morning)).isEmpty();
  }

  @Test
  void dayWithoutPeriodsIsClosed() {
    var monday = place(1, "09:00", "10:00", CLOSED_MONDAY);
    var r = run(LocalDate.of(2027, 3, 1), List.of());
    assertThat(r.warningsOf(monday.id())).containsExactly(ItineraryWarning.maybeClosed("Nghỉ"));
  }

  @Test
  void periodsPastMidnightBelongToThePreviousDay() {
    // Ngày 1 là thứ Bảy 06/03, ngày 2 là Chủ nhật 07/03.
    var inside = place(2, "00:30", "01:30", SATURDAY_NIGHT);
    var after = place(2, "02:30", "03:00", SATURDAY_NIGHT);
    var saturday = place(1, "19:00", "23:00", SATURDAY_NIGHT);
    var r = run(LocalDate.of(2027, 3, 6), List.of());
    assertThat(codes(r, inside)).isEmpty();
    assertThat(codes(r, after)).containsExactly("MAYBE_CLOSED");
    assertThat(codes(r, saturday)).isEmpty();
  }

  @Test
  void unknownHoursCustomAndUntimedAreNotChecked() {
    var unknown = place(1, "02:00", "03:00", OpeningHours.unknown());
    var untimed = place(1, null, null, CLOSED_MONDAY);
    var task = custom(1, "02:00", "03:00");
    var allDay =
        place(
            1,
            "02:00",
            "03:00",
            new OpeningHours(
                true, List.of(new OpeningHours.Day(1, List.of(new OpeningHours.Period(null, null, true))))));
    var r = run(LocalDate.of(2027, 3, 1), List.of());
    assertThat(codes(r, unknown)).containsExactly("OVERLAP");
    assertThat(codes(r, untimed)).isEmpty();
    assertThat(codes(r, task)).containsExactly("OVERLAP");
    assertThat(codes(r, allDay)).containsExactly("OVERLAP");
  }

  @Test
  void withoutDatesThereAreNoWarnings() {
    var a = custom(1, "08:00", "10:00");
    custom(1, "09:00", "11:00");
    var r = run(null, List.of());
    assertThat(codes(r, a)).isEmpty();
    assertThat(r.warningCount(1)).isZero();
  }

  @Test
  void openingTextShowsEveryPeriod() {
    var hours =
        new OpeningHours(
            true,
            List.of(
                new OpeningHours.Day(2, List.of(period("07:00", "11:00"), period("13:00", "17:00")))));
    assertThat(hours.textFor(TUESDAY)).isEqualTo("07:00–11:00, 13:00–17:00");
    assertThat(
            new OpeningHours(
                    true, List.of(new OpeningHours.Day(2, List.of(new OpeningHours.Period(null, null, true)))))
                .textFor(TUESDAY))
        .isEqualTo("Cả ngày");
  }
}
