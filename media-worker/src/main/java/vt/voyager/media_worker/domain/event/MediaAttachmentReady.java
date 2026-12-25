package vt.voyager.media_worker.domain.event;

import java.util.UUID;

/** {@code durationMs} là null với ảnh; video dùng sau. */
public record MediaAttachmentReady(
    UUID attachmentId, UUID assetId, int width, int height, Integer durationMs)
    implements DomainEvent {}
