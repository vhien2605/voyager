package vt.voyager.media_worker.domain.event;

public sealed interface DomainEvent
    permits MediaReady, MediaFailed, MediaAttachmentReady, MediaAttachmentFailed {}
