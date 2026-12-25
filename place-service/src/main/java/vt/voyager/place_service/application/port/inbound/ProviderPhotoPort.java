package vt.voyager.place_service.application.port.inbound;

import java.util.List;
import vt.voyager.place_service.application.dto.ProviderPhotoResult;
import vt.voyager.place_service.domain.value.PlaceId;

/** Ảnh provider của một Place; lỗi hay hết quota đều cho danh sách rỗng (FR-011). */
public interface ProviderPhotoPort {
  List<ProviderPhotoResult> providerPhotos(PlaceId id);
}
