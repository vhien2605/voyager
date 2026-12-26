package vt.voyager.recommend_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

public record SearchMessagesResponse(List<Item> items) {

  public record Item(UUID conversationId, long seq, String sentAt) {}
}
