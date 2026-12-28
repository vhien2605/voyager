package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import vt.voyager.place_service.application.dto.PlacePageResult;
import vt.voyager.place_service.application.dto.PlaceSummaryResult;
import vt.voyager.place_service.application.port.inbound.SearchPlacesPort;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;
import vt.voyager.place_service.domain.port.PhotoStorage;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.repository.RegionRepository;

public class SearchPlacesUseCase implements SearchPlacesPort {
  /** Giờ mở cửa của mọi Place được ghi theo giờ Việt Nam (RULE-02). */
  static final ZoneId PLACE_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

  private final PlaceRepository places;
  private final Clock clock;
  private final PhotoStorage storage;
  private final RegionRepository regions;

  public SearchPlacesUseCase(
      PlaceRepository places, Clock clock, PhotoStorage storage, RegionRepository regions) {
    this.places = places;
    this.clock = clock;
    this.storage = storage;
    this.regions = regions;
  }

  @Override
  public PlacePageResult search(PlaceSearchCriteria criteria) {
    checkRegion(criteria);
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
                        p.region(),
                        p.categories(),
                        p.thumbKey() == null ? null : storage.publicUrl(p.thumbKey()).toString(),
                        p.dataSources(),
                        p.rating()))
            .toList();
    return new PlacePageResult(items, criteria.page(), criteria.size(), page.total());
  }

  /** RULE-12: mã phải tồn tại; Destination phải thuộc Province khi có cả hai. */
  private void checkRegion(PlaceSearchCriteria criteria) {
    if (criteria.province() != null && regions.findProvince(criteria.province()).isEmpty()) {
      throw new InvalidPlaceInputException("INVALID_FILTER", "Tỉnh không tồn tại");
    }
    if (criteria.destination() != null) {
      var destination =
          regions
              .findDestination(criteria.destination())
              .orElseThrow(
                  () -> new InvalidPlaceInputException("INVALID_FILTER", "Khu du lịch không tồn tại"));
      if (criteria.province() != null && !destination.province().equals(criteria.province())) {
        throw new InvalidPlaceInputException(
            "INVALID_FILTER", "Khu du lịch không thuộc tỉnh đã chọn");
      }
    }
  }
}
