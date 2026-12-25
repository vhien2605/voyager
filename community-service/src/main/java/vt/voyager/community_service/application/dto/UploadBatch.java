package vt.voyager.community_service.application.dto;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.Upload;
import vt.voyager.community_service.domain.value.UserId;

/** Yêu cầu tải lên đã kiểm và đã có link, chờ ghi. */
public record UploadBatch(
    UUID conversationId,
    UserId owner,
    AttachmentKind kind,
    List<Upload> uploads,
    List<UploadSlot> slots) {}
