package vt.voyager.media_worker.application.usecase;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.media_worker.application.dto.DeleteAssetCommand;
import vt.voyager.media_worker.application.dto.PictureOutcome;
import vt.voyager.media_worker.application.dto.ProcessAttachmentCommand;
import vt.voyager.media_worker.application.dto.ProcessImageCommand;
import vt.voyager.media_worker.application.port.inbound.MediaPort;
import vt.voyager.media_worker.domain.aggregate.MediaAsset;
import vt.voyager.media_worker.domain.event.MediaAttachmentFailed;
import vt.voyager.media_worker.domain.event.MediaAttachmentReady;
import vt.voyager.media_worker.domain.event.MediaFailed;
import vt.voyager.media_worker.domain.event.MediaReady;
import vt.voyager.media_worker.domain.exception.InvalidImageException;
import vt.voyager.media_worker.domain.exception.TooManyPixelsException;
import vt.voyager.media_worker.domain.port.EventPublisherPort;
import vt.voyager.media_worker.domain.port.ImageProcessorPort;
import vt.voyager.media_worker.domain.port.ObjectStoragePort;
import vt.voyager.media_worker.domain.repository.InboxRepository;
import vt.voyager.media_worker.domain.repository.MediaAssetRepository;
import vt.voyager.media_worker.domain.repository.ProcessingJobRepository;
import vt.voyager.media_worker.domain.value.AvatarImages;
import vt.voyager.media_worker.domain.value.PictureImages;
import vt.voyager.media_worker.domain.value.PublicUrls;

@RequiredArgsConstructor
public class MediaUseCase implements MediaPort {
  private static final String INVALID_IMAGE = "INVALID_IMAGE";
  private static final String PROCESSING_FAILED = "PROCESSING_FAILED";
  private static final String INVALID_FILE = "INVALID_FILE";
  private static final String TOO_MANY_PIXELS = "TOO_MANY_PIXELS";

  private final ImageProcessorPort images;
  private final ObjectStoragePort storage;
  private final EventPublisherPort events;
  private final MediaAssetRepository assets;
  private final ProcessingJobRepository jobs;
  private final InboxRepository inbox;
  private final Clock clock;

  @Override
  public boolean isHandled(ProcessImageCommand command) {
    return inbox.isReceived(command.eventId())
        || jobs.isClaimed(command.userId(), command.requestSeq());
  }

  @Override
  public Optional<PublicUrls> upload(ProcessImageCommand command) {
    AvatarImages processed;
    try {
      processed = images.process(storage.readUpload(command.objectKey()));
    } catch (InvalidImageException e) {
      return Optional.empty();
    }
    return Optional.of(storage.publish(MediaAsset.idFor(command.eventId()), processed));
  }

  @Override
  public void record(ProcessImageCommand command, Optional<PublicUrls> urls) {
    if (!claim(command)) {
      return;
    }
    if (urls.isEmpty()) {
      events.publish(new MediaFailed(command.userId(), command.requestSeq(), INVALID_IMAGE));
      return;
    }
    UUID assetId = MediaAsset.idFor(command.eventId());
    assets.save(
        MediaAsset.avatar(assetId, command.userId(), command.requestSeq(), clock.instant()));
    events.publish(
        new MediaReady(
            command.userId(),
            command.requestSeq(),
            assetId,
            urls.get().url512(),
            urls.get().url128()));
  }

  @Override
  public void abandon(ProcessImageCommand command) {
    if (claim(command)) {
      events.publish(
          new MediaFailed(command.userId(), command.requestSeq(), PROCESSING_FAILED));
    }
  }

  @Override
  public boolean isHandled(ProcessAttachmentCommand command) {
    return inbox.isReceived(command.eventId())
        || assets.existsForAttachment(command.attachmentId());
  }

  @Override
  public PictureOutcome upload(ProcessAttachmentCommand command) {
    PictureImages processed;
    try {
      processed = images.processPicture(storage.readUpload(command.objectKey()));
    } catch (TooManyPixelsException e) {
      return PictureOutcome.failed(TOO_MANY_PIXELS);
    } catch (InvalidImageException e) {
      return PictureOutcome.failed(INVALID_FILE);
    }
    storage.publishPicture(MediaAsset.idFor(command.eventId()), processed);
    return PictureOutcome.stored(processed.width(), processed.height());
  }

  @Override
  public void record(ProcessAttachmentCommand command, PictureOutcome outcome) {
    if (!inbox.markReceived(command.eventId())) {
      return;
    }
    if (outcome.failureCode() != null) {
      events.publish(
          new MediaAttachmentFailed(command.attachmentId(), outcome.failureCode()));
      return;
    }
    UUID assetId = MediaAsset.idFor(command.eventId());
    if (assets.addAttachment(
        MediaAsset.image(assetId, command.ownerId(), command.attachmentId(), clock.instant()))) {
      events.publish(
          new MediaAttachmentReady(
              command.attachmentId(), assetId, outcome.width(), outcome.height(), null));
    }
  }

  @Override
  public void abandon(ProcessAttachmentCommand command) {
    if (inbox.markReceived(command.eventId())
        && !assets.existsForAttachment(command.attachmentId())) {
      events.publish(new MediaAttachmentFailed(command.attachmentId(), PROCESSING_FAILED));
    }
  }

  @Override
  public void removeUpload(ProcessAttachmentCommand command) {
    storage.removeUpload(command.objectKey());
  }

  @Override
  public void discardUnrecorded(UUID eventId) {
    UUID assetId = MediaAsset.idFor(eventId);
    if (!assets.exists(assetId)) {
      storage.remove(assetId);
    }
  }

  /** false nếu event hoặc yêu cầu này đã có kết quả. */
  private boolean claim(ProcessImageCommand command) {
    return inbox.markReceived(command.eventId())
        && jobs.claim(command.userId(), command.requestSeq());
  }

  @Override
  public boolean isHandled(DeleteAssetCommand command) {
    return inbox.isReceived(command.eventId());
  }

  @Override
  public void removeFiles(DeleteAssetCommand command) {
    storage.remove(command.assetId());
  }

  @Override
  public void recordDeletion(DeleteAssetCommand command) {
    if (inbox.markReceived(command.eventId())) {
      assets.delete(command.assetId());
    }
  }
}
