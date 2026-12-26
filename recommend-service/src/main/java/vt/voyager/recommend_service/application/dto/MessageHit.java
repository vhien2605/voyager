package vt.voyager.recommend_service.application.dto;

import java.time.Instant;
import java.util.UUID;

/** Một kết quả, cũng là con trỏ của trang sau. */
public record MessageHit(UUID conversationId, long seq, Instant sentAt) {}
