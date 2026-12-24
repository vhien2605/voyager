package vt.voyager.user_service.domain.value;

/**
 * Người hỏi có nhắn riêng được cho {@code userId} không: là bạn và không tài khoản nào bị khoá.
 * {@code blockedByMe} chỉ nói về việc chính người hỏi chặn.
 */
public record Messageable(UserId userId, boolean allowed, boolean blockedByMe) {}
