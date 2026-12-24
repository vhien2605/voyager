package vt.voyager.community_service.domain.value;

import java.time.Instant;
import java.util.UUID;

public record Message(
    long seq, UserId senderId, UUID clientMessageId, MessageKind kind, String text, Instant sentAt) {}
