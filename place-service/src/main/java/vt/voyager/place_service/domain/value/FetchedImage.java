package vt.voyager.place_service.domain.value;

/** Ảnh đã tải từ nguồn, đã qua kiểm content-type và kích thước (RULE-22). */
public record FetchedImage(String contentType, byte[] bytes) {}
