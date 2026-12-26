package vt.voyager.place_service.adapter.inbound.facade;

import org.springframework.stereotype.Component;
import vt.voyager.place_service.application.port.inbound.PhotoImportPort;

/** Cửa vào application cho job nhập ảnh. */
@Component
public class PhotoImportFacade {
  private final PhotoImportPort port;

  public PhotoImportFacade(PhotoImportPort port) {
    this.port = port;
  }

  public int runOnce(int maxItems) {
    return port.runOnce(maxItems);
  }
}
