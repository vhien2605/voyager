package vt.voyager.notification_service.domain.value;

/** Một kết nối đang mở và phiên của nó. */
public record ConnectionRef(String channelId, LoginSession session) {}
