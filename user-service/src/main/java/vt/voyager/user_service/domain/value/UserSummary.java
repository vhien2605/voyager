package vt.voyager.user_service.domain.value;

/** Phần ai cũng thấy của một User, dùng cho service khác. */
public record UserSummary(
    UserId userId, String username, String displayName, String url512, String url128) {}
