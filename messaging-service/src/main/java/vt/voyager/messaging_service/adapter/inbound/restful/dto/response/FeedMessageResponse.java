package vt.voyager.messaging_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.UUID;

public record FeedMessageResponse(UUID conversationId, long seq, Instant sentAt, String text) {}
