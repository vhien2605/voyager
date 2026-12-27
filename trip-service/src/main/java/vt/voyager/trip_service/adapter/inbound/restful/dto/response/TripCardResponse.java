package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record TripCardResponse(
    UUID id,
    String name,
    String status,
    LocalDate startDate,
    LocalDate endDate,
    List<DestinationResponse> destinations,
    int activityCount,
    Long budgetVnd,
    String myRole,
    PhotoResponse cover,
    Instant updatedAt) {}
