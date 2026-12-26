package vt.voyager.place_service.domain.value;

/** Một Google Link đến hạn: Place cần tra mã Google (ADR-022). {@code coordinates} có thể null. */
public record GoogleLinkItem(PlaceId placeId, String name, Coordinates coordinates, int attempts) {}
