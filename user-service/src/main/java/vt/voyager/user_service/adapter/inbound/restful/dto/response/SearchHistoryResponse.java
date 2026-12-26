package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SearchHistoryResponse(List<Item> items) {
  public record Item(UUID id, String text, Instant searchedAt) {}
}
