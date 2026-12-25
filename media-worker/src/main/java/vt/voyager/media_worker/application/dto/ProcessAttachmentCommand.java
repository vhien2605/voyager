package vt.voyager.media_worker.application.dto;

import java.util.UUID;

public record ProcessAttachmentCommand(
    UUID eventId, UUID attachmentId, UUID ownerId, String objectKey) {}
