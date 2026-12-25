package vt.voyager.place_service.domain.repository;

import java.time.LocalDateTime;
import java.util.Optional;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.PlacePage;

public interface PlaceRepository {
  Optional<Place> findById(PlaceId id);

  /**
   * Tìm theo criteria. {@code openAt} là giờ Việt Nam để lọc Open Now, hoặc {@code null} để không
   * lọc theo giờ.
   */
  PlacePage search(PlaceSearchCriteria criteria, LocalDateTime openAt);
}
