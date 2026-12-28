package vt.voyager.place_service.domain.value;

/** Tên và ảnh hiện tại của một User, theo user-service. */
public record Person(UserId userId, String username, String displayName, String avatarUrl128) {}
