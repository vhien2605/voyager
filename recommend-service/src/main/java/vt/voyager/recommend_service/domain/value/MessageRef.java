package vt.voyager.recommend_service.domain.value;

import java.util.UUID;

public record MessageRef(UUID conversationId, long seq) {}
