package vt.voyager.community_service.domain.value;

/** Đang đọc phần nào và tới đâu; {@code after} trống là đầu phần. */
public record FeedCursor(FeedSection section, PostPosition after) {}
