package vt.voyager.user_service.domain.event;

import java.util.UUID;

/** Một tài khoản vừa bị khoá hoặc mở khoá. Chỉ mang mã; bên nhận đọc lại danh sách đang khoá. */
public record UserLockChanged(UUID userId) implements DomainEvent {}
