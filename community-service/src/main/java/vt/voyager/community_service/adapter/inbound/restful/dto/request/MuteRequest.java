package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Nhận JsonNode vì Jackson mặc định tự đổi "true" hay 1 thành boolean. */
public record MuteRequest(JsonNode muted) {
  public boolean value() {
    if (muted == null || !muted.isBoolean()) {
      throw new InvalidFieldException("muted");
    }
    return muted.asBoolean();
  }
}
