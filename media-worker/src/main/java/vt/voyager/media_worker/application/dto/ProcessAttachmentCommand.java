package vt.voyager.media_worker.application.dto;

import java.util.UUID;
import vt.voyager.media_worker.domain.value.MediaKind;
import vt.voyager.media_worker.domain.value.Requester;

public record ProcessAttachmentCommand(
    UUID eventId,
    UUID attachmentId,
    UUID ownerId,
    String objectKey,
    MediaKind kind,
    Requester requester) {}
