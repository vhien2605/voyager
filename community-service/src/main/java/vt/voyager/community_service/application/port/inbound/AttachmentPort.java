package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.Gallery;
import vt.voyager.community_service.application.dto.UploadSlot;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.GalleryCursor;
import vt.voyager.community_service.domain.value.NewFile;

public interface AttachmentPort {
  /** Gọi ngoài giao dịch: hỏi user-service và kho rồi mới ghi bằng một câu lệnh. */
  List<UploadSlot> requestUploads(UUID me, UUID conversation, List<NewFile> files);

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
