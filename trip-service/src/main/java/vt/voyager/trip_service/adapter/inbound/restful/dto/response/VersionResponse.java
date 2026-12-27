package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** {@code VersionSummary} của bảng Interfaces; {@code note} vắng khi không có. */
public record VersionResponse(
    int number,
    String kind,
    @JsonInclude(JsonInclude.Include.NON_NULL) String note,
    MemberResponse createdBy,
    Instant createdAt,
    int activityCount,
    boolean latest) {}
