package vt.voyager.place_service.domain.value;

/** Curated Photo chưa gắn được Place nào mang mã OSM tương ứng (ADR-021). */
public record CuratedUnlinked(String osmRef, String fileTitle, String note) {}
