package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/** {@code ActivityView} của 03-design; giờ dạng "HH:mm". */
public record ActivityResponse(
    UUID id,
    String kind,
    String title,
    PlaceResponse place,
    Integer dayIndex,
    int position,
    String startTime,
    String endTime,
    String note,
    List<WarningResponse> warnings) {

  public record PlaceResponse(
      UUID id,
      String name,
      List<String> categories,
      Double latitude,
      Double longitude,
      PhotoResponse photo,
      boolean missing) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record WarningResponse(String code, Integer requiredMinutes, String openingToday) {}
}
