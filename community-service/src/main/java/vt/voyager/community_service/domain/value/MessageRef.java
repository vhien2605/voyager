package vt.voyager.community_service.domain.value;

import java.util.UUID;

/** Tin nào của cuộc trò chuyện nào. */
public record MessageRef(UUID conversationId, long seq) {}
