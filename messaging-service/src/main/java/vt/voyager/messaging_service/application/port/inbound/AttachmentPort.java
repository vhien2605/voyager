package vt.voyager.messaging_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.messaging_service.application.dto.Gallery;
import vt.voyager.messaging_service.application.dto.UploadBatch;
import vt.voyager.messaging_service.domain.value.AttachmentError;
import vt.voyager.messaging_service.domain.value.GalleryCursor;
import vt.voyager.messaging_service.domain.value.NewFile;

public interface AttachmentPort {
  /** Gọi ngoài giao dịch: mọi phép kiểm và link đã ký, chưa ghi gì. */
  UploadBatch prepareUploads(UUID me, UUID conversation, List<NewFile> files);

  /** Gọi trong giao dịch: xét giới hạn video rồi ghi. */
  void storeUploads(UploadBatch batch);

  Gallery list(UUID me, UUID conversation, GalleryCursor after, Integer size);

  /** Gọi trong giao dịch. */
  void ready(
      UUID eventId,
      UUID attachmentId,
      UUID assetId,
      Integer width,
      Integer height,
      Integer durationMs);

  /** Gọi trong giao dịch. */
  void failed(UUID eventId, UUID attachmentId, AttachmentError error);

  /** Một lô của job hằng giờ, gọi trong giao dịch; trả {@code true} khi còn việc. */
  boolean cleanUp();
}
