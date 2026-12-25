package vt.voyager.place_service.application.usecase;

import java.util.List;
import vt.voyager.place_service.application.dto.PlaceFiltersResult;
import vt.voyager.place_service.application.port.inbound.PlaceFiltersPort;
import vt.voyager.place_service.domain.repository.RegionRepository;
import vt.voyager.place_service.domain.value.Area;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.Province;

/**
 * Danh mục và {@code areas} cũ là mã cố định (thứ tự khai báo của enum). Province chỉ gồm tỉnh có
 * Place, cùng mọi Destination của chúng (FR-002 của place-ingest).
 */
public class PlaceFiltersUseCase implements PlaceFiltersPort {
  private final RegionRepository regions;

  public PlaceFiltersUseCase(RegionRepository regions) {
    this.regions = regions;
  }

  @Override
  public PlaceFiltersResult filters() {
    var provinces = regions.provincesWithPlaces();
    return new PlaceFiltersResult(
        List.of(PlaceCategory.values()),
        List.of(Area.values()),
        provinces,
        regions.destinationsOf(provinces.stream().map(Province::code).toList()));
  }
}
