package vt.voyager.user_service.application.dto;

import java.time.Instant;
import java.util.List;

public record ActivityPageResult(List<Item> items, int page, int size, long total) {
  public record Item(String type, Instant occurredAt) {}
}
