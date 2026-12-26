package vt.voyager.messaging_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

public record RemovedConversationsResponse(List<UUID> conversationIds) {}
