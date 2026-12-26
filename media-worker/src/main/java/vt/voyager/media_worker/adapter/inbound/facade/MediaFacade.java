package vt.voyager.media_worker.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.media_worker.application.dto.DeleteAssetCommand;
import vt.voyager.media_worker.application.dto.ProcessAttachmentCommand;
import vt.voyager.media_worker.application.dto.ProcessImageCommand;
import vt.voyager.media_worker.application.port.inbound.MediaPort;
import vt.voyager.media_worker.domain.value.MediaKind;
import vt.voyager.media_worker.domain.value.Requester;

/** Giữ ranh giới transaction: gọi storage và xử lý ảnh nằm ngoài, chỉ phần ghi database nằm trong. */
@Slf4j
@Component
@RequiredArgsConstructor
public class MediaFacade {
  private final MediaPort media;
  private final TransactionTemplate transaction;

  public void process(UUID eventId, UUID userId, long requestSeq, String objectKey) {
    var command = new ProcessImageCommand(eventId, userId, requestSeq, objectKey);
    if (media.isHandled(command)) {
      return;
    }
    var urls = media.upload(command);
    transaction.executeWithoutResult(status -> media.record(command, urls));
    if (urls.isPresent()) {
      // Lần giao trùng hoặc lần bỏ cuộc khác có thể đã ghi trước.
      discardUnrecorded(eventId);
    }
  }

  public void abandon(UUID eventId, UUID userId, long requestSeq, String objectKey) {
    var command = new ProcessImageCommand(eventId, userId, requestSeq, objectKey);
    transaction.executeWithoutResult(status -> media.abandon(command));
    discardUnrecorded(eventId);
  }

  public void processAttachment(
      UUID eventId, UUID attachmentId, UUID ownerId, String objectKey, Requester requester) {
    process(
        new ProcessAttachmentCommand(
            eventId, attachmentId, ownerId, objectKey, MediaKind.IMAGE, requester));
  }

  public void processVideo(
      UUID eventId, UUID attachmentId, UUID ownerId, String objectKey, Requester requester) {
    process(
        new ProcessAttachmentCommand(
            eventId, attachmentId, ownerId, objectKey, MediaKind.VIDEO, requester));
  }

  /**
   * Chết giữa các bước thì message được giao lại: chưa ghi thì làm lại (cùng khoá), đã ghi thì chỉ
   * còn dọn file gốc và file thừa.
   */
  private void process(ProcessAttachmentCommand command) {
    UUID eventId = command.eventId();
    if (!media.isHandled(command)) {
      try {
        var outcome = media.upload(command);
        transaction.executeWithoutResult(status -> media.record(command, outcome));
      } catch (RuntimeException e) {
        // Lần giao song song đã ghi xong và xoá file gốc thì lần này không còn việc gì.
        if (!media.isHandled(command)) {
          throw e;
        }
      }
    }
    discardUnrecorded(eventId);
    try {
      media.removeUpload(command);
    } catch (RuntimeException e) {
      // Kết quả đã ghi; bucket tải lên tự xoá sau một ngày.
      log.warn("Chưa xoá được file gốc của {}: {}", eventId, e.getClass().getSimpleName());
    }
  }

  /** File gốc giữ lại, bucket tải lên tự xoá sau một ngày. */
  public void abandonAttachment(
      UUID eventId, UUID attachmentId, UUID ownerId, String objectKey, Requester requester) {
    // Bỏ cuộc không phụ thuộc loại file.
    var command =
        new ProcessAttachmentCommand(
            eventId, attachmentId, ownerId, objectKey, MediaKind.IMAGE, requester);
    transaction.executeWithoutResult(status -> media.abandon(command));
    discardUnrecorded(eventId);
  }

  /** Xoá file trước, ghi sau: chết ở giữa thì message được giao lại và xoá lại, không sót file. */
  public void delete(UUID eventId, UUID assetId) {
    var command = new DeleteAssetCommand(eventId, assetId);
    if (media.isHandled(command)) {
      return;
    }
    media.removeFiles(command);
    transaction.executeWithoutResult(status -> media.recordDeletion(command));
  }

  /** Chỉ là dọn dẹp: lỗi ở đây không được làm hỏng kết quả đã ghi. */
  private void discardUnrecorded(UUID eventId) {
    try {
      media.discardUnrecorded(eventId);
    } catch (RuntimeException e) {
      log.warn("Chưa dọn được file của {}: {}", eventId, e.getMessage());
    }
  }
}
