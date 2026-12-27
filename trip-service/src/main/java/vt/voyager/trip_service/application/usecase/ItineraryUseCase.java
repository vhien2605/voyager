package vt.voyager.trip_service.application.usecase;

import java.time.Clock;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import vt.voyager.trip_service.application.dto.ItineraryView;
import vt.voyager.trip_service.domain.aggregate.Activity;
import vt.voyager.trip_service.domain.aggregate.Itinerary;
import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.exception.TripNotFoundException;
import vt.voyager.trip_service.domain.port.PlaceDirectory;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.repository.ItineraryRepository;
import vt.voyager.trip_service.domain.repository.TripRepository;
import vt.voyager.trip_service.domain.service.DefaultTimes;
import vt.voyager.trip_service.domain.service.ItineraryAnalyzer;
import vt.voyager.trip_service.domain.value.ActivityInput;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.ActivityPatch;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;
import vt.voyager.trip_service.domain.value.TimeSlot;
import vt.voyager.trip_service.domain.value.TripAction;
import vt.voyager.trip_service.domain.value.TripDetails;

/** Xem và sửa lịch trình hiện hành (FR-009, FR-010, FR-011). */
public class ItineraryUseCase {
  private final TripRepository trips;
  private final ItineraryRepository itineraries;
  private final PlaceDirectory places;
  private final TransactionRunner tx;
  private final Clock clock;

  public ItineraryUseCase(
      TripRepository trips,
      ItineraryRepository itineraries,
      PlaceDirectory places,
      TransactionRunner tx,
      Clock clock) {
    this.trips = trips;
    this.itineraries = itineraries;
    this.places = places;
    this.tx = tx;
    this.clock = clock;
  }

  public ItineraryView view(UUID user, UUID tripId) {
    Trip trip = load(tripId);
    trip.require(user, TripAction.VIEW);
    return view(trip, itineraries.load(tripId));
  }

  /**
   * FR-009: tra Place ngoài transaction sau khi đã kiểm quyền, rồi thêm vào cuối nhóm. Có ngày mà
   * không có giờ thì nhận giờ mặc định (RULE-20).
   */
  public ItineraryView add(UUID user, UUID tripId, long expected, ActivityInput input) {
    load(tripId).require(user, TripAction.EDIT);
    PlaceSnapshot place =
        input.placeId() == null
            ? null
            : places
                .find(input.placeId())
                .orElseThrow(() -> RuleViolationException.unprocessable("PLACE_NOT_FOUND"));
    return write(
        user,
        tripId,
        expected,
        (trip, itinerary) -> {
          LocalTime start = input.startTime();
          LocalTime end = input.endTime();
          if (input.dayIndex() != null && !input.timed()) {
            TimeSlot slot = defaults(itinerary, input.dayIndex(), place);
            start = slot == null ? null : slot.start();
            end = slot == null ? null : slot.end();
          }
          itinerary.add(
              UUID.randomUUID(),
              place == null ? ActivityKind.CUSTOM : ActivityKind.PLACE,
              input.title(),
              place,
              input.dayIndex(),
              start,
              end,
              input.note(),
              trip.details().dayCount());
        });
  }

  /** FR-009, FR-010: đổi chỗ trước, rồi giờ, tiêu đề và ghi chú. */
  public ItineraryView update(
      UUID user, UUID tripId, UUID activityId, long expected, ActivityPatch patch) {
    return write(
        user,
        tripId,
        expected,
        (trip, itinerary) -> {
          Activity activity = itinerary.find(activityId);
          if (patch.moves()) {
            Integer target = patch.dayGiven() ? patch.dayIndex() : activity.dayIndex();
            TimeSlot slot =
                activity.dayIndex() == null && target != null
                    ? defaults(itinerary, target, activity.place())
                    : null;
            itinerary.move(
                activityId, target, patch.position(), trip.details().dayCount(), slot);
          }
          if (patch.retime()) {
            itinerary.retime(activityId, patch.startTime(), patch.endTime());
          }
          if (patch.titleGiven()) {
            itinerary.rename(activityId, patch.title());
          }
          if (patch.noteGiven()) {
            itinerary.annotate(activityId, patch.note());
          }
        });
  }

  public ItineraryView remove(UUID user, UUID tripId, UUID activityId, long expected) {
    return write(user, tripId, expected, (trip, itinerary) -> itinerary.remove(activityId));
  }

  /** RULE-20; Travel Leg tính ở TASK-004, đến lúc đó thời gian di chuyển là 0. */
  private static TimeSlot defaults(Itinerary itinerary, int day, PlaceSnapshot place) {
    LocalTime lastEnd = itinerary.lastTimed(day).map(Activity::endTime).orElse(null);
    Integer suggested = place == null ? null : place.suggestedDurationMinutes();
    return DefaultTimes.next(lastEnd, 0, suggested).orElse(null);
  }

  /**
   * Quyền (404/403) → Revision (412) → Trip sửa được (409) → luật của lịch trình → lưu lịch trình
   * và tăng Revision của Trip, trong một transaction.
   */
  private ItineraryView write(
      UUID user, UUID tripId, long expected, BiConsumer<Trip, Itinerary> change) {
    tx.inTransaction(
        () -> {
          Trip trip = load(tripId);
          trip.require(user, TripAction.EDIT);
          trip.checkRevision(expected);
          trip.requireEditable();
          Itinerary itinerary = itineraries.load(tripId);
          change.accept(trip, itinerary);
          itineraries.save(itinerary);
          trips.save(trip, clock.instant());
          return null;
        });
    return view(user, tripId);
  }

  private Trip load(UUID tripId) {
    return trips.find(tripId).orElseThrow(TripNotFoundException::new);
  }

  static ItineraryView view(Trip trip, Itinerary itinerary) {
    TripDetails details = trip.details();
    var analysis = ItineraryAnalyzer.analyze(itinerary, details.startDate(), List.of());
    var days = new ArrayList<ItineraryView.Day>();
    for (int i = 1; i <= details.dayCount(); i++) {
      var items =
          itinerary.group(i).stream()
              .map(a -> new ItineraryView.Item(a, analysis.warningsOf(a.id())))
              .toList();
      days.add(
          new ItineraryView.Day(i, details.dateOf(i), items, List.of(), analysis.warningCount(i)));
    }
    var unscheduled =
        itinerary.group(null).stream().map(a -> new ItineraryView.Item(a, List.of())).toList();
    return new ItineraryView(trip.revision(), days, unscheduled, itinerary.size(), 0, 0);
  }
}
