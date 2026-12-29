package vt.voyager.place_service.adapter.inbound.restful.dto.response;

/** Kiểu {@code ReviewPhoto} của voyager-ui; link chỉ có khi READY. */
public record ReviewPhotoResponse(
    String id,
    String status,
    Integer width,
    Integer height,
    String url480,
    String url1080,
    String url2048,
    String error) {}
