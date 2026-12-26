package vt.voyager.user_service.domain.event;

import java.util.UUID;

/**
 * Tên, username hoặc trạng thái khoá của một User vừa đổi, nên chỉ mục tìm người phải đọc lại.
 * Chỉ mang mã.
 */
public record UserSearchChanged(UUID userId) implements DomainEvent {}
