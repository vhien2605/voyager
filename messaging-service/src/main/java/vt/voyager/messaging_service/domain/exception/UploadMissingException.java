package vt.voyager.messaging_service.domain.exception;

import java.util.List;
import java.util.UUID;

/** Đã xin link nhưng kho chưa có file. */
public class UploadMissingException extends RuntimeException {
  private final transient List<UUID> attachmentIds;

  public UploadMissingException(List<UUID> attachmentIds) {
    super("Có file chưa tải lên xong");
    this.attachmentIds = attachmentIds;
  }

  public List<UUID> getAttachmentIds() {
    return attachmentIds;
  }
}
