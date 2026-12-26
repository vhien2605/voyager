package vt.voyager.place_service.domain.value;

/** Một dòng {@code place_photos} đã có của Place, kể cả dòng {@code REMOVED} (RULE-15). */
public record ExistingPhoto(int position, String sourcePageUrl, boolean removed) {}
