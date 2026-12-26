package vt.voyager.messaging_service.application.dto;

import java.util.List;
import java.util.UUID;
import vt.voyager.messaging_service.domain.value.AttachmentKind;
import vt.voyager.messaging_service.domain.value.UserId;

/** Yêu cầu tải lên đã kiểm và đã có link, chờ ghi. */
public record UploadBatch(
    UUID conversationId,
    UserId owner,
    AttachmentKind kind,
    List<UploadSlot> slots) {}
