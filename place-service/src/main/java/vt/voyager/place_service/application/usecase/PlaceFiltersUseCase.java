package vt.voyager.place_service.application.usecase;

import java.util.List;
import vt.voyager.place_service.application.dto.PlaceFiltersResult;
import vt.voyager.place_service.application.port.inbound.PlaceFiltersPort;
import vt.voyager.place_service.domain.value.Area;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** Mã cố định nên không cần đọc DB; thứ tự là thứ tự khai báo của enum (FR-005). */
public class PlaceFiltersUseCase implements PlaceFiltersPort {
  @Override
  public PlaceFiltersResult filters() {
    return new PlaceFiltersResult(List.of(PlaceCategory.values()), List.of(Area.values()));
  }
}
