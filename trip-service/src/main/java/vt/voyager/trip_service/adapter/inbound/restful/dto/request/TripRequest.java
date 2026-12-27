package vt.voyager.trip_service.adapter.inbound.restful.dto.request;

import java.time.LocalDate;
import java.util.List;

/** {@code TripInput} của bảng Interfaces. */
public record TripRequest(
    String name,
    String description,
    LocalDate startDate,
    LocalDate endDate,
    Integer travelers,
    Long budgetVnd,
    List<String> goals,
    String goalNote,
    List<DestinationRequest> destinations) {}
