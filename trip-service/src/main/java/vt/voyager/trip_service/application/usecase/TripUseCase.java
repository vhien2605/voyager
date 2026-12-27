package vt.voyager.trip_service.application.usecase;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import vt.voyager.trip_service.application.dto.TripUpdate;
import vt.voyager.trip_service.application.dto.TripView;
import vt.voyager.trip_service.domain.aggregate.Invitation;
import vt.voyager.trip_service.domain.aggregate.Itinerary;
import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.exception.TripNotFoundException;
import vt.voyager.trip_service.domain.port.RegionDirectory;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.port.UserDirectory;
import vt.voyager.trip_service.domain.repository.ItineraryRepository;
import vt.voyager.trip_service.domain.repository.MembershipRepository;
import vt.voyager.trip_service.domain.repository.TripRepository;
import vt.voyager.trip_service.domain.value.DestinationCode;
import vt.voyager.trip_service.domain.value.DestinationRef;
import vt.voyager.trip_service.domain.value.TripAction;
import vt.voyager.trip_service.domain.value.TripDetails;
import vt.voyager.trip_service.domain.value.TripExtras;
import vt.voyager.trip_service.domain.value.TripPage;
import vt.voyager.trip_service.domain.value.TripRole;
import vt.voyager.trip_service.domain.value.TripStatus;
import vt.voyager.trip_service.domain.value.TripTab;

/** Tạo, xem và liệt kê Trip (FR-001, FR-003). */
public class TripUseCase {
  private final TripRepository trips;
  private final ItineraryRepository itineraries;
  private final RegionDirectory regions;
  private final MembershipRepository memberships;
  private final UserDirectory users;
  private final TransactionRunner tx;
  private final Clock clock;

  public TripUseCase(
      TripRepository trips,
      ItineraryRepository itineraries,
      RegionDirectory regions,
      MembershipRepository memberships,
      UserDirectory users,
      TransactionRunner tx,
      Clock clock) {
    this.trips = trips;
    this.itineraries = itineraries;
    this.regions = regions;
    this.memberships = memberships;
    this.users = users;
    this.tx = tx;
    this.clock = clock;
  }

  public TripView create(UUID user, TripDetails details, List<DestinationCode> destinations) {
    List<DestinationRef> resolved = resolve(destinations);
    Trip trip = Trip.create(UUID.randomUUID(), user, details, resolved, clock.instant());
    tx.inTransaction(
        () -> {
          trips.create(trip);
          return null;
        });
    return new TripView(
        trip, TripRole.OWNER, new TripExtras(0, null), users.summaries(Set.of(user)), List.of());
  }

  /** Trip mà người gọi là thành viên; người ngoài nhận 404 (FR-008). */
  public TripView get(UUID user, UUID tripId) {
    Trip trip = load(tripId);
    TripRole role = trip.require(user, TripAction.VIEW);
    // Chỉ OWNER thấy lời mời chờ (ADR-034).
    List<Invitation> pending = role == TripRole.OWNER ? memberships.pendingOf(tripId) : null;
    var ids = new HashSet<UUID>();
    trip.members().forEach(m -> ids.add(m.userId()));
    if (pending != null) {
      pending.forEach(i -> ids.add(i.userId()));
    }
    return new TripView(trip, role, trips.extras(tripId), users.summaries(ids), pending);
  }

  /**
   * FR-004: sửa thông tin; PATCH thay mọi trường trừ điểm đến. Trip ngắn đi thì Activity của ngày bị
   * bỏ vào cuối Unscheduled (RULE-09).
   */
  public TripUpdate update(UUID user, UUID tripId, long expected, TripDetails details) {
    int moved =
        tx.inTransaction(
            () -> {
              Trip trip = load(tripId);
              trip.require(user, TripAction.EDIT);
              trip.checkRevision(expected);
              trip.update(details);
              Itinerary itinerary = itineraries.load(tripId);
              int count = itinerary.shrinkTo(trip.details().dayCount());
              if (count > 0) {
                itineraries.save(itinerary);
              }
              trips.save(trip, clock.instant());
              return count;
            });
    return new TripUpdate(get(user, tripId), moved);
  }

  /** FR-002: tra tên ở place-service ngoài transaction, rồi thay danh sách. */
  public TripView replaceDestinations(
      UUID user, UUID tripId, long expected, List<DestinationCode> codes) {
    load(tripId).require(user, TripAction.EDIT);
    List<DestinationRef> resolved = resolve(codes);
    return write(
        user, tripId, expected, TripAction.EDIT, trip -> trip.replaceDestinations(resolved));
  }

  /** FR-005: chuyển trạng thái do OWNER chọn. */
  public TripView changeStatus(UUID user, UUID tripId, long expected, TripStatus target) {
    return write(
        user,
        tripId,
        expected,
        TripAction.CHANGE_STATUS,
        trip ->
            trip.changeStatus(
                target, target == TripStatus.CONFIRMED && trips.hasScheduledActivity(tripId)));
  }

  /** FR-004: xoá Trip nháp hoặc đã huỷ cùng mọi dữ liệu con. */
  public void delete(UUID user, UUID tripId, long expected) {
    tx.inTransaction(
        () -> {
          Trip trip = load(tripId);
          trip.require(user, TripAction.DELETE);
          trip.checkRevision(expected);
          trip.requireDeletable();
          trips.delete(trip);
          return null;
        });
  }

  /**
   * FR-017: mọi thành viên sao chép được, kể cả Trip đã xong hay đã huỷ. Bản sao là Trip nháp mới
   * của người gọi, cùng thông tin, điểm đến và Activity (id mới, giữ Place Snapshot).
   */
  public TripView copy(UUID user, UUID tripId) {
    UUID copyId = UUID.randomUUID();
    tx.inTransaction(
        () -> {
          Trip source = load(tripId);
          source.require(user, TripAction.COPY);
          Trip copy =
              Trip.create(
                  copyId,
                  user,
                  source.details().asCopy(),
                  source.destinations(),
                  clock.instant());
          Itinerary itinerary = Itinerary.restore(copyId, List.of());
          itinerary.restoreFrom(
              itineraries.load(tripId).snapshot(source.destinations()),
              copy.details().dayCount());
          trips.create(copy);
          itineraries.save(itinerary);
          return null;
        });
    return get(user, copyId);
  }

  /**
   * Khung chung của lệnh ghi: quyền (404/403) → Revision (412) → luật của aggregate → lưu có điều
   * kiện Revision, tất cả trong một transaction.
   */
  private TripView write(
      UUID user, UUID tripId, long expected, TripAction action, Consumer<Trip> change) {
    tx.inTransaction(
        () -> {
          Trip trip = load(tripId);
          trip.require(user, action);
          trip.checkRevision(expected);
          change.accept(trip);
          trips.save(trip, clock.instant());
          return null;
        });
    return get(user, tripId);
  }

  Trip load(UUID tripId) {
    return trips.find(tripId).orElseThrow(TripNotFoundException::new);
  }

  public TripPage list(UUID user, TripTab tab, int page, int size) {
    if (size < 1 || size > 50) {
      throw new InvalidInputException("size", "RANGE");
    }
    if (page < 0) {
      throw new InvalidInputException("page", "RANGE");
    }
    return trips.listFor(user, tab, page, size);
  }

  /**
   * Tra tên ở place-service (RULE-08). Kiểm trùng và giới hạn trước để không gọi mạng thừa; mã lạ
   * thì 422 {@code REGION_NOT_FOUND}.
   */
  List<DestinationRef> resolve(List<DestinationCode> codes) {
    var placeholders =
        codes.stream().map(c -> new DestinationRef(c.kind(), c.code(), c.code())).toList();
    Trip.checkDestinations(placeholders);
    var out = new ArrayList<DestinationRef>();
    for (DestinationCode code : codes) {
      out.add(
          regions
              .find(code)
              .orElseThrow(() -> RuleViolationException.unprocessable("REGION_NOT_FOUND")));
    }
    return out;
  }
}
