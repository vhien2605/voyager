package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.PostUploadBatch;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.NewFile;

/**
 * File của bài viết: xin tải (bước đầu ngoài giao dịch, bước sau trong giao dịch), kết quả xử lý và
 * việc dọn hằng giờ.
 */
public interface PostFilePort {
  PostUploadBatch prepareUploads(UUID me, List<NewFile> files);

  void storeUploads(PostUploadBatch batch);

  /** Kết quả xử lý xong; chạy trong giao dịch, event lặp thì bỏ qua. */
  void ready(
      UUID eventId,
      UUID attachmentId,
      UUID assetId,
      Integer width,
      Integer height,
      Integer durationMs);

  /** Kết quả xử lý hỏng; chạy trong giao dịch, event lặp thì bỏ qua. */
  void failed(UUID eventId, UUID attachmentId, AttachmentError error);

  /** Một lô của việc dọn hằng giờ, trong giao dịch; trả {@code true} khi có thể còn việc. */
  boolean cleanUp();
}
