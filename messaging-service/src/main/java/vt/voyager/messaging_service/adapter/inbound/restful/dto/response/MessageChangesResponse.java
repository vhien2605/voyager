package vt.voyager.messaging_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;

public record MessageChangesResponse(List<FeedMessageResponse> items, Next next) {

  public record Next(Instant since, String afterId) {}
}
