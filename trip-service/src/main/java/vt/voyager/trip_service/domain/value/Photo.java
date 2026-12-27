package vt.voyager.trip_service.domain.value;

/** Ảnh của một Place kèm Photo Attribution, chép từ place-service. */
public record Photo(
    String thumbnailUrl,
    String displayUrl,
    String author,
    String license,
    String licenseUrl,
    String sourceUrl) {}
