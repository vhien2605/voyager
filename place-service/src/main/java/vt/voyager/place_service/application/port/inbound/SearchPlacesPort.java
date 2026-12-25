package vt.voyager.place_service.application.port.inbound;

import vt.voyager.place_service.application.dto.PlacePageResult;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;

public interface SearchPlacesPort {
  PlacePageResult search(PlaceSearchCriteria criteria);
}
