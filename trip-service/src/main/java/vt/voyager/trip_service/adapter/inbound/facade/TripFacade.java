package vt.voyager.trip_service.adapter.inbound.facade;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.DestinationRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.DestinationsRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.StatusRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.TripPatchRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.TripRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripDetailResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripPageResponse;
import vt.voyager.trip_service.application.usecase.TripLifecycleUseCase;
import vt.voyager.trip_service.application.usecase.TripUseCase;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.value.DestinationCode;
import vt.voyager.trip_service.domain.value.TripDetails;
import vt.voyager.trip_service.domain.value.TripStatus;
import vt.voyager.trip_service.domain.value.TripTab;

/** Cửa duy nhất từ REST vào use case Trip (C-07). */
@Component
public class TripFacade {
  private final TripUseCase trips;
  private final TripLifecycleUseCase lifecycle;

  public TripFacade(TripUseCase trips, TripLifecycleUseCase lifecycle) {
    this.trips = trips;
    this.lifecycle = lifecycle;
  }

  public TripDetailResponse update(UUID user, UUID tripId, long expected, TripPatchRequest request) {
    var details =
        TripDetails.of(
            request.name(),
            request.description(),
            request.startDate(),
            request.endDate(),
            request.travelers(),
            request.budgetVnd(),
            request.goals(),
            request.goalNote());
    var result = trips.update(user, tripId, expected, details);
    return TripResponses.detail(result.view(), result.movedToUnscheduled());
  }

  public TripDetailResponse replaceDestinations(
      UUID user, UUID tripId, long expected, DestinationsRequest request) {
    if (request.destinations() == null) {
      throw new InvalidInputException("destinations", "REQUIRED");
    }
    return TripResponses.detail(
        trips.replaceDestinations(user, tripId, expected, destinations(request.destinations())),
        null);
  }

  public TripDetailResponse changeStatus(
      UUID user, UUID tripId, long expected, StatusRequest request) {
    return TripResponses.detail(
        trips.changeStatus(user, tripId, expected, target(request.target())), null);
  }

  public void delete(UUID user, UUID tripId, long expected) {
    trips.delete(user, tripId, expected);
  }

  /** Job vòng đời (ADR-037); trả số Trip đã đổi trạng thái. */
  public int advanceLifecycle() {
    return lifecycle.advance();
  }

  static TripStatus target(String value) {
    try {
      return TripStatus.valueOf(value);
    } catch (IllegalArgumentException | NullPointerException e) {
      throw new InvalidInputException("target", "UNKNOWN");
    }
  }

  public TripDetailResponse create(UUID user, TripRequest request) {
    var details =
        TripDetails.of(
            request.name(),
            request.description(),
            request.startDate(),
            request.endDate(),
            request.travelers(),
            request.budgetVnd(),
            request.goals(),
            request.goalNote());
    return TripResponses.detail(
        trips.create(user, details, destinations(request.destinations())), null);
  }

  public TripDetailResponse copy(UUID user, UUID tripId) {
    return TripResponses.detail(trips.copy(user, tripId), null);
  }

  public TripDetailResponse get(UUID user, UUID tripId) {
    return TripResponses.detail(trips.get(user, tripId), null);
  }

  public TripPageResponse list(UUID user, String tab, int page, int size) {
    return TripResponses.page(trips.list(user, tab(tab), page, size));
  }

  static TripTab tab(String value) {
    try {
      return TripTab.valueOf(value);
    } catch (IllegalArgumentException e) {
      throw new InvalidInputException("tab", "UNKNOWN");
    }
  }

  static List<DestinationCode> destinations(List<DestinationRequest> requests) {
    var out = new ArrayList<DestinationCode>();
    for (DestinationRequest r : requests == null ? List.<DestinationRequest>of() : requests) {
      if (r == null || r.kind() == null || r.code() == null || r.code().isBlank()) {
        throw new InvalidInputException("destinations", "REQUIRED");
      }
      out.add(new DestinationCode(r.kind(), r.code().strip()));
    }
    return out;
  }
}
