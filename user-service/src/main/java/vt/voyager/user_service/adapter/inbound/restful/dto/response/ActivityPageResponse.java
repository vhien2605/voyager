package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;

public record ActivityPageResponse(List<Item> items, int page, int size, long total) {
  public record Item(String type, Instant occurredAt) {}
}
