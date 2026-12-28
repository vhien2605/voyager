package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.List;

/** Hợp đồng JSON của GET /api/places/{placeId}. Trường không có giá trị vẫn có mặt với null. */
public record PlaceDetailResponse(
    String id,
    String name,
    String description,
    String area,
    RegionOption province,
    RegionOption destination,
    String address,
    String website,
    List<String> categories,
    Double latitude,
    Double longitude,
    OpeningHours openingHours,
    TicketPrice ticketPrice,
    Integer suggestedDurationMinutes,
    List<Photo> photos,
    String dataUpdatedOn,
    boolean providerPhotosAvailable,
    List<String> dataSources,
    RatingSummaryResponse rating) {

  public record OpeningHours(boolean known, List<Day> days) {}

  public record Day(int dayOfWeek, List<Period> periods) {}

  public record Period(String opens, String closes, boolean allDay) {}

  /** Ảnh CC kèm ghi công (RULE-05); {@code source} là WIKIMEDIA_COMMONS hoặc FLICKR. */
  public record Photo(
      String thumbnailUrl,
      String displayUrl,
      String author,
      String license,
      String licenseUrl,
      String sourceUrl,
      String source) {}

  public record TicketPrice(int minVnd, int maxVnd, String note) {}
}
