package vt.voyager.trip_service.adapter.inbound.facade;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.DestinationRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.TripRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripDetailResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripPageResponse;
import vt.voyager.trip_service.application.usecase.TripUseCase;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.value.DestinationCode;
import vt.voyager.trip_service.domain.value.TripDetails;
import vt.voyager.trip_service.domain.value.TripTab;

/** Cửa duy nhất từ REST vào use case Trip (C-07). */
@Component
public class TripFacade {
  private final TripUseCase trips;

  public TripFacade(TripUseCase trips) {
    this.trips = trips;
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
