package vt.voyager.trip_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import vt.voyager.trip_service.application.dto.ItineraryView;
import vt.voyager.trip_service.application.dto.SavedVersion;
import vt.voyager.trip_service.application.dto.VersionSummary;
import vt.voyager.trip_service.domain.aggregate.Itinerary;
import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.exception.NotFoundException;
import vt.voyager.trip_service.domain.exception.TripNotFoundException;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.repository.ItineraryRepository;
import vt.voyager.trip_service.domain.repository.TripRepository;
import vt.voyager.trip_service.domain.repository.VersionRepository;
import vt.voyager.trip_service.domain.value.FieldError;
import vt.voyager.trip_service.domain.value.ItinerarySnapshot;
import vt.voyager.trip_service.domain.value.ItineraryVersion;
import vt.voyager.trip_service.domain.value.TripAction;
import vt.voyager.trip_service.domain.value.UserText;
import vt.voyager.trip_service.domain.value.VersionKind;

/**
 * Itinerary Version (FR-014): lưu, xem trước, khôi phục. Lệnh ghi tăng Revision của Trip trước
 * (khoá dòng Trip), rồi mới thêm phiên bản, nên hai lệnh đồng thời không lấy trùng số.
 */
public class VersionUseCase {
  static final int NOTE_MAX = 200;

  private final TripRepository trips;
  private final ItineraryRepository itineraries;
  private final VersionRepository versions;
  private final ItineraryUseCase views;
  private final TransactionRunner tx;
  private final Clock clock;

  public VersionUseCase(
      TripRepository trips,
      ItineraryRepository itineraries,
      VersionRepository versions,
      ItineraryUseCase views,
      TransactionRunner tx,
      Clock clock) {
    this.trips = trips;
    this.itineraries = itineraries;
    this.versions = versions;
    this.views = views;
    this.tx = tx;
    this.clock = clock;
  }

  /** Mới trước; bản đầu danh sách là {@code latest}. */
  public List<VersionSummary> list(UUID user, UUID tripId) {
    Trip trip = load(tripId);
    trip.require(user, TripAction.VIEW);
    var list = versions.list(tripId);
    return IntStream.range(0, list.size())
        .mapToObj(i -> summary(trip, list.get(i), i == 0))
        .toList();
  }

  /** Lưu tay: ghi chú ≤ 200 ký tự sau khi trim (RULE-24). */
  public SavedVersion save(UUID user, UUID tripId, long expected, String note) {
    var errors = new ArrayList<FieldError>();
    String text = UserText.optional("note", note, NOTE_MAX, false, errors);
    if (!errors.isEmpty()) {
      throw new InvalidInputException(errors);
    }
    return tx.inTransaction(
        () -> {
          Trip trip = writable(user, tripId, expected);
          ItinerarySnapshot snapshot = itineraries.load(tripId).snapshot(trip.destinations());
          Instant now = clock.instant();
          trips.save(trip, now);
          ItineraryVersion version =
              versions.add(tripId, VersionKind.MANUAL, text, user, now, snapshot);
          return new SavedVersion(summary(trip, version, true), expected + 1);
        });
  }

  /** Nội dung của một phiên bản theo số ngày hiện tại của Trip; không đổi gì. */
  public ItineraryView preview(UUID user, UUID tripId, int number) {
    Trip trip = load(tripId);
    trip.require(user, TripAction.VIEW);
    Itinerary itinerary = Itinerary.restore(tripId, List.of());
    itinerary.restoreFrom(find(tripId, number), trip.details().dayCount());
    return views.view(trip, itinerary);
  }

  /**
   * Khôi phục: lưu bản hiện tại thành {@code BEFORE_RESTORE}, rồi thay điểm đến và mọi Activity
   * bằng bản chụp (RULE-13).
   */
  public ItineraryView restore(UUID user, UUID tripId, int number, long expected) {
    tx.inTransaction(
        () -> {
          Trip trip = writable(user, tripId, expected);
          ItinerarySnapshot snapshot = find(tripId, number);
          snapshot.requireSupported();
          Itinerary itinerary = itineraries.load(tripId);
          ItinerarySnapshot before = itinerary.snapshot(trip.destinations());
          itinerary.restoreFrom(snapshot, trip.details().dayCount());
          trip.replaceDestinations(snapshot.destinations());
          Instant now = clock.instant();
          trips.save(trip, now);
          versions.add(tripId, VersionKind.BEFORE_RESTORE, null, user, now, before);
          itineraries.save(itinerary);
          return null;
        });
    return views.view(user, tripId);
  }

  /** Quyền (404/403) → Revision (412) → Trip sửa được (409). */
  private Trip writable(UUID user, UUID tripId, long expected) {
    Trip trip = load(tripId);
    trip.require(user, TripAction.EDIT);
    trip.checkRevision(expected);
    trip.requireEditable();
    return trip;
  }

  private ItinerarySnapshot find(UUID tripId, int number) {
    return versions
        .snapshot(tripId, number)
        .orElseThrow(() -> new NotFoundException("VERSION_NOT_FOUND"));
  }

  private static VersionSummary summary(Trip trip, ItineraryVersion version, boolean latest) {
    return new VersionSummary(version, trip.roleOf(version.createdBy()).orElse(null), latest);
  }

  private Trip load(UUID tripId) {
    return trips.find(tripId).orElseThrow(TripNotFoundException::new);
  }
}
