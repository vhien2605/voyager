package vt.voyager.place_service.adapter.inbound.facade;

import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.ProviderPhotosResponse;
import vt.voyager.place_service.application.port.inbound.ProviderPhotoPort;
import vt.voyager.place_service.domain.value.PlaceId;

/** Cửa vào application cho ảnh provider. */
@Component
public class ProviderPhotoFacade {
  private final ProviderPhotoPort port;

  public ProviderPhotoFacade(ProviderPhotoPort port) {
    this.port = port;
  }

  public ProviderPhotosResponse providerPhotos(PlaceId id) {
    return new ProviderPhotosResponse(
        port.providerPhotos(id).stream()
            .map(
                p ->
                    new ProviderPhotosResponse.Photo(
                        p.url(),
                        p.widthPx(),
                        p.heightPx(),
                        p.attributions().stream()
                            .map(a -> new ProviderPhotosResponse.Attribution(a.displayName(), a.uri()))
                            .toList()))
            .toList());
  }
}
