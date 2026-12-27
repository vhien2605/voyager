package vt.voyager.trip_service.adapter.inbound.restful.dto.request;

import java.time.LocalDate;
import java.util.List;

/** {@code TripPatch}: mọi trường của {@code TripInput} trừ điểm đến; {@code null} là xoá giá trị. */
public record TripPatchRequest(
    String name,
    String description,
    LocalDate startDate,
    LocalDate endDate,
    Integer travelers,
    Long budgetVnd,
    List<String> goals,
    String goalNote) {}
