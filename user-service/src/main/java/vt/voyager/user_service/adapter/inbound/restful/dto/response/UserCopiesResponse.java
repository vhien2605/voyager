package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

public record UserCopiesResponse(List<Item> items, UUID next) {

  public record Item(UUID id, String name, String username, boolean locked) {}
}
