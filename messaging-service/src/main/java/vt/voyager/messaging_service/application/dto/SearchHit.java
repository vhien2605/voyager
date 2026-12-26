package vt.voyager.messaging_service.application.dto;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.messaging_service.domain.value.SearchCursor;
import vt.voyager.messaging_service.domain.value.UserId;

/** Một tin trùng từ khoá, chữ còn nguyên. */
public record SearchHit(
    UUID conversationId, long seq, UserId senderId, Instant sentAt, String text) {}
