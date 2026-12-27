package vt.voyager.trip_service.adapter.inbound.restful.dto.request;

import java.util.List;

/** Thân {@code PUT …/destinations}: danh sách mới, theo thứ tự (FR-002). */
public record DestinationsRequest(List<DestinationRequest> destinations) {}
