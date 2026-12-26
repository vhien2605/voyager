package vt.voyager.place_service.adapter.outbound.client;

import java.util.List;
import vt.voyager.place_service.domain.port.ProviderPhotoSource;
import vt.voyager.place_service.domain.value.ProviderPhoto;

/** Dùng khi không có key Google: không bao giờ gọi ra ngoài. */
public class DisabledProviderPhotoSource implements ProviderPhotoSource {
  @Override
  public List<ProviderPhoto> fetch(String externalId, int max) {
    return List.of();
  }

  @Override
  public boolean enabled() {
    return false;
  }
}
