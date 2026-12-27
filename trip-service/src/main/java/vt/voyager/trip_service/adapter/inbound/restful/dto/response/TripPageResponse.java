package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record TripPageResponse(List<TripCardResponse> items, int page, int size, long total) {}
