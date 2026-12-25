package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import vt.voyager.place_service.domain.value.Region;

/** {@code {"code","label"}} của Province hoặc Destination trong response. */
public record RegionOption(String code, String label) {
  public static RegionOption province(Region region) {
    return new RegionOption(region.provinceCode(), region.provinceLabel());
  }

  /** {@code null} khi Place không thuộc Destination nào. */
  public static RegionOption destination(Region region) {
    return region.hasDestination()
        ? new RegionOption(region.destinationCode(), region.destinationLabel())
        : null;
  }
}
