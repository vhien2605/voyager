package vt.voyager.notification_service.domain.value;

import java.time.Instant;

/** Một tin đẩy xuống; mọi tab của người nhận thấy cùng một {@code id}. */
public record PushMessage(String id, String type, Instant at, Object data) {}
