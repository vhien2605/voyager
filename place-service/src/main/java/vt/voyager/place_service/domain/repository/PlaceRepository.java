package vt.voyager.place_service.domain.repository;

import java.util.Optional;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.PlacePage;

public interface PlaceRepository {
  Optional<Place> findById(PlaceId id);

  PlacePage search(PlaceSearchCriteria criteria);
}
