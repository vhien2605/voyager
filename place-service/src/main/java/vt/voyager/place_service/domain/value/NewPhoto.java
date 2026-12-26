package vt.voyager.place_service.domain.value;

/** Ảnh sẽ được chèn vào {@code place_photos} với trạng thái {@code PENDING} (ADR-019). */
public record NewPhoto(
    int position,
    String sourcePageUrl,
    String thumbSourceUrl,
    String displaySourceUrl,
    String author,
    String license,
    String licenseUrl) {}
