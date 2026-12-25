package vt.voyager.place_service.application.usecase;

import vt.voyager.place_service.application.dto.PlacePageResult;
import vt.voyager.place_service.application.dto.PlaceSummaryResult;
import vt.voyager.place_service.application.port.inbound.SearchPlacesPort;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.repository.PlaceRepository;

public class SearchPlacesUseCase implements SearchPlacesPort {
  private final PlaceRepository places;

  public SearchPlacesUseCase(PlaceRepository places) {
    this.places = places;
  }

  @Override
  public PlacePageResult search(PlaceSearchCriteria criteria) {
    var page = places.search(criteria);
    var items =
        page.items().stream()
            .map(p -> new PlaceSummaryResult(p.id(), p.name(), p.area(), p.categories(), null))
            .toList();
    return new PlacePageResult(items, criteria.page(), criteria.size(), page.total());
  }
}
