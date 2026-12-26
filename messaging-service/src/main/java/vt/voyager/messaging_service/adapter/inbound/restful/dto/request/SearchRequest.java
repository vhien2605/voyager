package vt.voyager.messaging_service.adapter.inbound.restful.dto.request;

import java.util.UUID;

public record SearchRequest(String q, UUID conversationId, String cursor) {}
