package vt.voyager.community_service.domain.event;

import java.util.UUID;

/** Nhờ media-worker xoá file đã xử lý mà không còn ai dùng được. */
public record MediaDeleteRequested(UUID assetId) implements DomainEvent {}
