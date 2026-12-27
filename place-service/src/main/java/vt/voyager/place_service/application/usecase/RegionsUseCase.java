package vt.voyager.place_service.application.usecase;

import vt.voyager.place_service.application.dto.RegionsResult;
import vt.voyager.place_service.application.port.inbound.RegionsPort;
import vt.voyager.place_service.domain.repository.RegionRepository;
import vt.voyager.place_service.domain.value.Province;

/** Đủ 34 Province, kể cả tỉnh chưa có Place, để chọn điểm đến của Trip (ADR-030 của trip-core). */
public class RegionsUseCase implements RegionsPort {
  private final RegionRepository regions;

  public RegionsUseCase(RegionRepository regions) {
    this.regions = regions;
  }

  @Override
  public RegionsResult regions() {
    var provinces = regions.provinces();
    return new RegionsResult(
        provinces, regions.destinationsOf(provinces.stream().map(Province::code).toList()));
  }
}
