package vt.voyager.trip_service.domain.value;

import java.time.Instant;
import java.util.UUID;

/** Thông tin một Itinerary Version, không kèm bản chụp. {@code number} tăng dần theo Trip. */
public record ItineraryVersion(
    int number,
    VersionKind kind,
    String note,
    UUID createdBy,
    Instant createdAt,
    int activityCount) {}
