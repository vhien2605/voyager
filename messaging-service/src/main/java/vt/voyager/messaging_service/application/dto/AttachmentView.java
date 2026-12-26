package vt.voyager.messaging_service.application.dto;

import java.util.UUID;
import vt.voyager.messaging_service.domain.value.AttachmentError;
import vt.voyager.messaging_service.domain.value.AttachmentKind;
import vt.voyager.messaging_service.domain.value.AttachmentStatus;

/** Một file như màn hình cần. {@code assetId}, kích thước chỉ có khi {@code READY}. */
public record AttachmentView(
    UUID id,
    AttachmentKind kind,
    AttachmentStatus status,
    UUID assetId,
    Integer width,
    Integer height,
    Integer durationMs,
    AttachmentError error) {}
