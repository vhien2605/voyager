package vt.voyager.media_worker.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.media_worker.application.dto.DeleteAssetCommand;
import vt.voyager.media_worker.application.dto.ProcessImageCommand;
import vt.voyager.media_worker.application.port.inbound.MediaPort;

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
