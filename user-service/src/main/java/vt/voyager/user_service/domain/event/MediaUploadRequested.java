package vt.voyager.user_service.domain.event;

import java.util.UUID;

public record MediaUploadRequested(
    UUID userId, long requestSeq, String objectKey, String contentType) implements DomainEvent {}
