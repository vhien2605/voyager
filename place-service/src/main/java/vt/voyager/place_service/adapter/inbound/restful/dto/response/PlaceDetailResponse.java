package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.List;

/** Hợp đồng JSON của GET /api/places/{placeId}. Trường không có giá trị vẫn có mặt với null. */
public record PlaceDetailResponse(
    String id,
    String name,
    String description,
    String area,
    String address,
    List<String> categories,
    Double latitude,
    Double longitude,
    OpeningHours openingHours,
    TicketPrice ticketPrice,
    Integer suggestedDurationMinutes,
    List<Object> photos,
    String dataUpdatedOn,
    boolean providerPhotosAvailable) {

  public record OpeningHours(boolean known, List<Day> days) {}

  public record Day(int dayOfWeek, List<Period> periods) {}

  public record Period(String opens, String closes, boolean allDay) {}

  public record TicketPrice(int minVnd, int maxVnd, String note) {}
}
