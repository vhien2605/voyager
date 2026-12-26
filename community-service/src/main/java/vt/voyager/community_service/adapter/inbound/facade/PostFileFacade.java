package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.UploadRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.UploadResponse;
import vt.voyager.community_service.application.port.inbound.PostFilePort;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.NewFile;

@Component
@RequiredArgsConstructor
public class PostFileFacade {
  private final PostFilePort files;
  private final TransactionTemplate transactions;

  public UploadResponse requestUploads(UUID me, UploadRequest request) {
    var declared =
        request.files() == null
            ? null
            : request.files().stream()
                .map(
                    it -> it == null ? null : new NewFile(it.kind(), it.contentType(), it.size()))
                .toList();
    // Ký link gọi kho nên ở ngoài giao dịch.
    var batch = files.prepareUploads(me, declared);
    transactions.executeWithoutResult(status -> files.storeUploads(batch));
    return new UploadResponse(
        batch.slots().stream()
            .map(
                it ->
                    new UploadResponse.Slot(it.attachmentId(), it.uploadUrl(), it.expiresAt()))
            .toList());
  }

  public void ready(
      UUID eventId,
      UUID attachmentId,
      UUID assetId,
      Integer width,
      Integer height,
      Integer durationMs) {
    transactions.executeWithoutResult(
        status -> files.ready(eventId, attachmentId, assetId, width, height, durationMs));
  }

  public void failed(UUID eventId, UUID attachmentId, AttachmentError error) {
    transactions.executeWithoutResult(status -> files.failed(eventId, attachmentId, error));
  }

  /** Mỗi lô một giao dịch, tới khi hết việc. */
  public void cleanUp() {
    while (Boolean.TRUE.equals(transactions.execute(status -> files.cleanUp()))) {
      // Còn lô đầy thì làm tiếp.
    }
  }
}
