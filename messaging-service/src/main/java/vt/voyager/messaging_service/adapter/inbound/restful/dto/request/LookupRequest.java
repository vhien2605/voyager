package vt.voyager.messaging_service.adapter.inbound.restful.dto.request;

import java.util.List;
import java.util.UUID;

public record LookupRequest(List<Ref> ids) {

  public record Ref(UUID conversationId, Long seq) {}
}
