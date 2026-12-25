package vt.voyager.media_worker.application.port.inbound;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.media_worker.application.dto.AttachmentOutcome;
import vt.voyager.media_worker.application.dto.DeleteAssetCommand;
import vt.voyager.media_worker.application.dto.ProcessAttachmentCommand;
import vt.voyager.media_worker.application.dto.ProcessImageCommand;
import vt.voyager.media_worker.domain.value.PublicUrls;

/**
 * Mỗi yêu cầu đi theo các bước: hỏi đã xử lý chưa, làm việc với storage ngoài transaction, rồi ghi
 * kết quả trong một transaction ngắn.
 */
public interface MediaPort {
  boolean isHandled(ProcessImageCommand command);

  /** Ngoài transaction. Rỗng nếu file không phải ảnh dùng được. */
  Optional<PublicUrls> upload(ProcessImageCommand command);

  /** Trong transaction. {@code urls} rỗng là ảnh không dùng được. */
  void record(ProcessImageCommand command, Optional<PublicUrls> urls);

  /** Trong transaction. Bỏ cuộc: báo thất bại, trừ khi yêu cầu đã có kết quả. */
  void abandon(ProcessImageCommand command);

  /** Ngoài transaction, sau khi ghi: xoá file của event này nếu không có asset nào giữ chúng. */
  void discardUnrecorded(UUID eventId);

  boolean isHandled(ProcessAttachmentCommand command);

  /** Ngoài transaction. */
  AttachmentOutcome upload(ProcessAttachmentCommand command);

  /** Trong transaction. */
  void record(ProcessAttachmentCommand command, AttachmentOutcome outcome);

  /** Trong transaction. */
  void abandon(ProcessAttachmentCommand command);

  /** Ngoài transaction, sau khi đã ghi kết quả. */
  void removeUpload(ProcessAttachmentCommand command);

  boolean isHandled(DeleteAssetCommand command);

  /** Ngoài transaction; gọi lại nhiều lần vẫn được. */
  void removeFiles(DeleteAssetCommand command);

  /** Trong transaction. */
  void recordDeletion(DeleteAssetCommand command);
}
