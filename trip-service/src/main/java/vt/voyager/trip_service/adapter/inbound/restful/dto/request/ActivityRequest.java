package vt.voyager.trip_service.adapter.inbound.restful.dto.request;

/** {@code ActivityInput} của 03-design; giờ dạng "HH:mm". */
public record ActivityRequest(
    String placeId,
    String title,
    Integer dayIndex,
    String startTime,
    String endTime,
    String note) {}
