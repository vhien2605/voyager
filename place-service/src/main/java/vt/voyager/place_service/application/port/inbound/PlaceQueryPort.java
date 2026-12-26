package vt.voyager.place_service.application.port.inbound;

import vt.voyager.place_service.application.dto.PlaceDetailResult;
import vt.voyager.place_service.domain.value.PlaceId;

public interface PlaceQueryPort {
  /** Chi tiết theo Place ID; không tồn tại thì ném {@code PlaceNotFoundException}. */
  PlaceDetailResult detail(PlaceId id);
}
