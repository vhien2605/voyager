package vt.voyager.trip_service.application.usecase;

import java.time.Clock;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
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
import vt.voyager.trip_service.domain.port.RoutePlanner;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.repository.ItineraryRepository;
import vt.voyager.trip_service.domain.repository.TripRepository;
import vt.voyager.trip_service.domain.service.DefaultTimes;
import vt.voyager.trip_service.domain.service.ItineraryAnalyzer;
import vt.voyager.trip_service.domain.service.TravelLegs;
import vt.voyager.trip_service.domain.value.ActivityInput;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.ActivityPatch;
import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;
import vt.voyager.trip_service.domain.value.TimeSlot;
import vt.voyager.trip_service.domain.value.TravelLeg;
import vt.voyager.trip_service.domain.value.TripAction;
import vt.voyager.trip_service.domain.value.TripDetails;

/** Xem và sửa lịch trình hiện hành (FR-009, FR-010, FR-011). */
public class ItineraryUseCase {
  private final TripRepository trips;
  private final ItineraryRepository itineraries;
  private final PlaceDirectory places;
  private final RoutePlanner routes;
  private final TransactionRunner tx;
  private final Clock clock;

  public ItineraryUseCase(
      TripRepository trips,
      ItineraryRepository itineraries,
      PlaceDirectory places,
      RoutePlanner routes,
      TransactionRunner tx,
      Clock clock) {
    this.trips = trips;
    this.itineraries = itineraries;
    this.places = places;
    this.routes = routes;
    this.tx = tx;
    this.clock = clock;
  }

  public ItineraryView view(UUID user, UUID tripId) {
    Trip trip = load(tripId);
    trip.require(user, TripAction.VIEW);
    return view(trip, itineraries.load(tripId));
  }

  ItineraryView view(Trip trip, Itinerary itinerary) {
    TripDetails details = trip.details();
    var legsByDay = new HashMap<Integer, List<TravelLeg>>();
    var allLegs = new ArrayList<TravelLeg>();
    for (int i = 1; i <= details.dayCount(); i++) {
      var legs = TravelLegs.of(itinerary.group(i), routes);
      legsByDay.put(i, legs);
      allLegs.addAll(legs);
    }
    var analysis = ItineraryAnalyzer.analyze(itinerary, details.startDate(), allLegs);
    var days = new ArrayList<ItineraryView.Day>();
    for (int i = 1; i <= details.dayCount(); i++) {
      var items =
          itinerary.group(i).stream()
              .map(a -> new ItineraryView.Item(a, analysis.warningsOf(a.id())))
              .toList();
      days.add(
          new ItineraryView.Day(
              i, details.dateOf(i), items, legsByDay.get(i), analysis.warningCount(i)));
    }
    var unscheduled =
        itinerary.group(null).stream().map(a -> new ItineraryView.Item(a, List.of())).toList();
    long seconds = allLegs.stream().mapToLong(TravelLeg::durationSeconds).sum();
    long meters = allLegs.stream().mapToLong(TravelLeg::distanceMeters).sum();
    return new ItineraryView(trip.revision(), days, unscheduled, itinerary.size(), seconds, meters);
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
    Travel travel =
        input.dayIndex() != null && !input.timed()
            ? travel(itineraries.load(tripId), input.dayIndex(), place)
            : Travel.NONE;
    return write(
        user,
        tripId,
        expected,
        (trip, itinerary) -> {
          LocalTime start = input.startTime();
          LocalTime end = input.endTime();
          if (input.dayIndex() != null && !input.timed()) {
            TimeSlot slot = defaults(itinerary, input.dayIndex(), place, travel);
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
    Travel travel = Travel.NONE;
    if (patch.dayGiven() && patch.dayIndex() != null) {
      load(tripId).require(user, TripAction.EDIT);
      Itinerary before = itineraries.load(tripId);
      var moving = before.activities().stream().filter(a -> a.id().equals(activityId)).findFirst();
      if (moving.isPresent() && moving.get().dayIndex() == null) {
        travel = travel(before, patch.dayIndex(), moving.get().place());
      }
    }
    Travel found = travel;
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
                    ? defaults(itinerary, target, activity.place(), found)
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

  /** Thời gian đi từ Activity có giờ muộn nhất của ngày tới Place mới; tính trước transaction. */
  record Travel(UUID fromActivityId, int minutes) {
    static final Travel NONE = new Travel(null, 0);
  }

  private Travel travel(Itinerary itinerary, int day, PlaceSnapshot place) {
    var last = itinerary.lastTimed(day);
    if (place == null || !place.hasPosition() || last.isEmpty()) {
      return Travel.NONE;
    }
    var from = TravelLegs.coordinates(last.get());
    if (from == null) {
      return Travel.NONE;
    }
    var to = new Coordinates(place.latitude(), place.longitude());
    var route = TravelLegs.between(from, to, routes);
    return new Travel(last.get().id(), (route.durationSeconds() + 59) / 60);
  }

  /**
   * RULE-20. Thời gian đi chỉ dùng khi Activity có giờ muộn nhất vẫn là Activity đã tính lúc trước
   * transaction; người khác vừa đổi ngày đó thì coi là 0.
   */
  private static TimeSlot defaults(
      Itinerary itinerary, int day, PlaceSnapshot place, Travel travel) {
    var last = itinerary.lastTimed(day);
    LocalTime lastEnd = last.map(Activity::endTime).orElse(null);
    int minutes =
        last.isPresent() && last.get().id().equals(travel.fromActivityId()) ? travel.minutes() : 0;
    Integer suggested = place == null ? null : place.suggestedDurationMinutes();
    return DefaultTimes.next(lastEnd, minutes, suggested).orElse(null);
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

}
