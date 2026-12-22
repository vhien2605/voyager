package vt.voyager.media_worker.application.usecase;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.media_worker.application.dto.DeleteAssetCommand;
import vt.voyager.media_worker.application.dto.ProcessImageCommand;
import vt.voyager.media_worker.application.port.inbound.MediaPort;
import vt.voyager.media_worker.domain.aggregate.MediaAsset;
import vt.voyager.media_worker.domain.event.MediaFailed;
import vt.voyager.media_worker.domain.event.MediaReady;
import vt.voyager.media_worker.domain.exception.InvalidImageException;
import vt.voyager.media_worker.domain.port.EventPublisherPort;
import vt.voyager.media_worker.domain.port.ImageProcessorPort;
import vt.voyager.media_worker.domain.port.ObjectStoragePort;
import vt.voyager.media_worker.domain.repository.InboxRepository;
import vt.voyager.media_worker.domain.repository.MediaAssetRepository;
import vt.voyager.media_worker.domain.repository.ProcessingJobRepository;
import vt.voyager.media_worker.domain.value.AvatarImages;
import vt.voyager.media_worker.domain.value.PublicUrls;

@RequiredArgsConstructor
public class MediaUseCase implements MediaPort {
  private static final String INVALID_IMAGE = "INVALID_IMAGE";

  private final ImageProcessorPort images;
  private final ObjectStoragePort storage;
  private final EventPublisherPort events;
  private final MediaAssetRepository assets;
  private final ProcessingJobRepository jobs;
  private final InboxRepository inbox;
  private final Clock clock;

  @Override
  public void process(ProcessImageCommand command) {
    if (!inbox.markReceived(command.eventId())
        || !jobs.claim(command.userId(), command.requestSeq())) {
      return;
    }
    AvatarImages processed;
    try {
      processed = images.process(storage.readUpload(command.objectKey()));
    } catch (InvalidImageException e) {
      events.publish(new MediaFailed(command.userId(), command.requestSeq(), INVALID_IMAGE));
      return;
    }
    UUID assetId = UUID.randomUUID();
    PublicUrls urls = storage.publish(assetId, processed);
    assets.save(new MediaAsset(assetId, command.userId(), command.requestSeq(), clock.instant()));
    events.publish(
        new MediaReady(
            command.userId(), command.requestSeq(), assetId, urls.url512(), urls.url128()));
  }

  @Override
  public void delete(DeleteAssetCommand command) {
    if (inbox.markReceived(command.eventId())) {
      storage.remove(command.assetId());
      assets.delete(command.assetId());
    }
  }
}
