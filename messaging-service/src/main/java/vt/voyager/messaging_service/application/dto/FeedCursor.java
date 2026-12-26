package vt.voyager.messaging_service.application.dto;

import java.time.Instant;

/** Vị trí trong dòng các tin đã đổi: giờ đổi và mã của tin cuối đã đọc; {@code id} null là từ đầu giờ đó. */
public record FeedCursor(Instant changedAt, String id) {}
