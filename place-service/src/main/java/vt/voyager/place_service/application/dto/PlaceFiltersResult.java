package vt.voyager.place_service.application.dto;

import java.util.List;
import vt.voyager.place_service.domain.value.Area;
import vt.voyager.place_service.domain.value.Destination;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.Province;

/** Giá trị bộ lọc theo thứ tự cố định của FR-005. */
public record PlaceFiltersResult(
    List<PlaceCategory> categories,
    List<Area> areas,
    List<Province> provinces,
    List<Destination> destinations) {}
