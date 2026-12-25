package vt.voyager.community_service.domain.value;

import java.util.UUID;

/** File của người gửi trong kho chứa file gốc. */
public record StoredUpload(UUID attachmentId, AttachmentKind kind, String objectKey) {}
