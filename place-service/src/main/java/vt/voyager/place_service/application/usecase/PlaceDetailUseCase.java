package vt.voyager.place_service.application.usecase;

import vt.voyager.place_service.application.dto.PlaceDetailResult;
import vt.voyager.place_service.application.port.inbound.PlaceQueryPort;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.value.PlaceId;

public class PlaceDetailUseCase implements PlaceQueryPort {
  private final PlaceRepository places;

  public PlaceDetailUseCase(PlaceRepository places) {
    this.places = places;
  }

  @Override
  public PlaceDetailResult detail(PlaceId id) {
    var place = places.findById(id).orElseThrow(PlaceNotFoundException::new);
    return new PlaceDetailResult(
        place.id(),
        place.name(),
        place.description(),
        place.area(),
        place.address(),
        place.categories(),
        place.coordinates(),
        place.openingHours().known(),
        place.openingHours().weekView(),
        place.ticketPrice(),
        place.suggestedDurationMinutes(),
        place.dataUpdatedOn(),
        false);
  }
}
