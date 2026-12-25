package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import vt.voyager.place_service.application.dto.PlacePageResult;
import vt.voyager.place_service.application.dto.PlaceSummaryResult;
import vt.voyager.place_service.application.port.inbound.SearchPlacesPort;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.port.PhotoStorage;
import vt.voyager.place_service.domain.repository.PlaceRepository;

public class SearchPlacesUseCase implements SearchPlacesPort {
  /** Giờ mở cửa của mọi Place được ghi theo giờ Việt Nam (RULE-02). */
  static final ZoneId PLACE_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

  private final PlaceRepository places;
  private final Clock clock;
  private final PhotoStorage storage;

  public SearchPlacesUseCase(PlaceRepository places, Clock clock, PhotoStorage storage) {
    this.places = places;
    this.clock = clock;
    this.storage = storage;
  }

  @Override
  public PlacePageResult search(PlaceSearchCriteria criteria) {
    LocalDateTime openAt =
        criteria.openNow() ? LocalDateTime.ofInstant(clock.instant(), PLACE_ZONE) : null;
    var page = places.search(criteria, openAt);
    var items =
        page.items().stream()
            .map(
                p ->
                    new PlaceSummaryResult(
                        p.id(),
                        p.name(),
                        p.area(),
                        p.categories(),
                        p.thumbKey() == null ? null : storage.publicUrl(p.thumbKey()).toString()))
            .toList();
    return new PlacePageResult(items, criteria.page(), criteria.size(), page.total());
  }
}
