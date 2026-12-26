package vt.voyager.place_service.application.port.inbound;

import vt.voyager.place_service.application.dto.PlaceFiltersResult;

public interface PlaceFiltersPort {
  PlaceFiltersResult filters();
}
