package vt.voyager.trip_service.application.usecase;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import vt.voyager.trip_service.application.dto.TripView;
import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.exception.TripNotFoundException;
import vt.voyager.trip_service.domain.port.RegionDirectory;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.repository.TripRepository;
import vt.voyager.trip_service.domain.value.DestinationCode;
import vt.voyager.trip_service.domain.value.DestinationRef;
import vt.voyager.trip_service.domain.value.TripAction;
import vt.voyager.trip_service.domain.value.TripDetails;
import vt.voyager.trip_service.domain.value.TripExtras;
import vt.voyager.trip_service.domain.value.TripPage;
import vt.voyager.trip_service.domain.value.TripRole;
import vt.voyager.trip_service.domain.value.TripTab;

/** Tạo, xem và liệt kê Trip (FR-001, FR-003). */
public class TripUseCase {
  private final TripRepository trips;
  private final RegionDirectory regions;
  private final TransactionRunner tx;
  private final Clock clock;

  public TripUseCase(
      TripRepository trips, RegionDirectory regions, TransactionRunner tx, Clock clock) {
    this.trips = trips;
    this.regions = regions;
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
    return new TripView(trip, TripRole.OWNER, new TripExtras(0, null));
  }

  /** Trip mà người gọi là thành viên; người ngoài nhận 404 (FR-008). */
  public TripView get(UUID user, UUID tripId) {
    Trip trip = load(tripId);
    TripRole role = trip.require(user, TripAction.VIEW);
    return new TripView(trip, role, trips.extras(tripId));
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
