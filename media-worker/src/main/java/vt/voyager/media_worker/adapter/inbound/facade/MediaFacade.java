package vt.voyager.media_worker.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.media_worker.application.dto.DeleteAssetCommand;
import vt.voyager.media_worker.application.dto.ProcessImageCommand;
import vt.voyager.media_worker.application.port.inbound.MediaPort;

@Component
@RequiredArgsConstructor
public class MediaFacade {
  private final MediaPort media;

  @Transactional
  public void process(UUID eventId, UUID userId, long requestSeq, String objectKey) {
    media.process(new ProcessImageCommand(eventId, userId, requestSeq, objectKey));
  }

  @Transactional
  public void delete(UUID eventId, UUID assetId) {
    media.delete(new DeleteAssetCommand(eventId, assetId));
  }
}
