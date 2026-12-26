package vt.voyager.place_service.domain.value;

/** Toạ độ lấy từ nguồn mở (OSM hoặc Wikidata), không bao giờ từ Google. */
public record Coordinates(double latitude, double longitude) {}
