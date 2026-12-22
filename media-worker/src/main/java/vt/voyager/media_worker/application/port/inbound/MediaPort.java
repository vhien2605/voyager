package vt.voyager.media_worker.application.port.inbound;

import vt.voyager.media_worker.application.dto.DeleteAssetCommand;
import vt.voyager.media_worker.application.dto.ProcessImageCommand;

public interface MediaPort {
  void process(ProcessImageCommand command);

  void delete(DeleteAssetCommand command);
}
