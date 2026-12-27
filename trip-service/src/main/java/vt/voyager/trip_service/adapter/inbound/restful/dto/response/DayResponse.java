package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import java.time.LocalDate;
import java.util.List;

public record DayResponse(
    int index,
    LocalDate date,
    List<ActivityResponse> activities,
    List<LegResponse> legs,
    int warningCount) {}
