package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import java.util.UUID;

public record SearchRequest(String q, UUID conversationId, String cursor) {}
