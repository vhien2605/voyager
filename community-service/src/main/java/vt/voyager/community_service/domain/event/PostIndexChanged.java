package vt.voyager.community_service.domain.event;

import java.util.UUID;

/** Nội dung cần tìm hoặc số người của bài đổi; bên nhận đọc lại. */
public record PostIndexChanged(UUID postId, long version) implements DomainEvent {}
