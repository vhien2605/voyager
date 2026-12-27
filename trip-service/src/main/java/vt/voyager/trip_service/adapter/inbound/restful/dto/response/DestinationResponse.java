package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import vt.voyager.trip_service.domain.value.DestinationRef;

public record DestinationResponse(String kind, String code, String name) {
  public static DestinationResponse of(DestinationRef d) {
    return new DestinationResponse(d.kind().name(), d.code(), d.name());
  }
}
