package vt.voyager.messaging_service.application.dto;

import java.time.Instant;
import java.util.UUID;

/** Một tin cho Search index; {@code text} null là không được tìm thấy nữa (thu hồi, dòng hệ thống). */
public record FeedMessage(
    UUID conversationId, long seq, Instant sentAt, String text, FeedCursor cursor) {}
