package vt.voyager.user_service.domain.event;

import java.util.UUID;

public record MediaDeleteRequested(UUID assetId) implements DomainEvent {}
