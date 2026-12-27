package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import java.util.UUID;

/** Travel Leg; {@code geometry} là polyline6. */
public record LegResponse(
    UUID fromActivityId,
    UUID toActivityId,
    long durationSeconds,
    long distanceMeters,
    String geometry,
    String source) {}
