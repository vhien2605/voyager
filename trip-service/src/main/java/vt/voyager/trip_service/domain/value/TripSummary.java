package vt.voyager.trip_service.domain.value;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Một thẻ của trang danh sách (TripCard), đọc từ DB cho một người xem. */
public record TripSummary(
    UUID id,
    String name,
    TripStatus status,
    LocalDate startDate,
    LocalDate endDate,
    List<DestinationRef> destinations,
    int activityCount,
    Long budgetVnd,
    TripRole myRole,
    Photo cover,
    Instant updatedAt) {}
