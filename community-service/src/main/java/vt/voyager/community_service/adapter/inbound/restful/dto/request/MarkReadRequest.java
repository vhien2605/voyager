package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Nhận JsonNode vì Jackson mặc định tự đổi "5" hay 1.5 thành số. */
public record MarkReadRequest(JsonNode seq) {
  public long value() {
    if (seq == null || !seq.isIntegralNumber() || !seq.canConvertToLong()) {
      throw new InvalidFieldException("seq");
    }
    return seq.asLong();
  }
}
