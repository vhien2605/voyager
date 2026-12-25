package vt.voyager.media_worker.domain.event;

import java.util.UUID;

public record MediaAttachmentFailed(UUID attachmentId, String code) implements DomainEvent {}
