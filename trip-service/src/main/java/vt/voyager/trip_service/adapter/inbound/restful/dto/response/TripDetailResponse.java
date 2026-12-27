package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * {@code TripDetail}. {@code pendingInvitations} chỉ có khi OWNER xem; {@code movedToUnscheduled}
 * chỉ có trong câu trả lời của PATCH.
 */
public record TripDetailResponse(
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
    Instant updatedAt,
    String description,
    int travelers,
    List<String> goals,
    String goalNote,
    long revision,
    List<MemberResponse> members,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<InvitationResponse> pendingInvitations,
    int dayCount,
    @JsonInclude(JsonInclude.Include.NON_NULL) Integer movedToUnscheduled) {}
