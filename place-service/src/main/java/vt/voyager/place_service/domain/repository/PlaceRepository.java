package vt.voyager.place_service.domain.repository;

import java.util.Optional;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.value.PlaceId;

public interface PlaceRepository {
  Optional<Place> findById(PlaceId id);
}
