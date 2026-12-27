package vt.voyager.trip_service.adapter.inbound.restful.dto.request;

import vt.voyager.trip_service.domain.value.DestinationKind;

public record DestinationRequest(DestinationKind kind, String code) {}
