package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Nhóm không được cấp quyền thì vắng hẳn trong JSON. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AiProfileResponse(
    UUID userId,
    Basics profile,
    Interests interests,
    Budget budget,
    List<Activity> activity) {

  public record Basics(
      String displayName, String bio, String location, String language, String currency) {}

  public record Interests(List<String> styles, List<String> interests) {}

  public record Budget(Long budgetMinor, String budgetCurrency) {}

  public record Activity(String type, Instant occurredAt) {}
}
