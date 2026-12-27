package vt.voyager.trip_service.domain.value;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Bản sao dữ liệu Place mà trip-service giữ cho một Place Activity (ADR-029). Không phải nguồn sự
 * thật; {@code missing} là place-service đã báo Place không còn.
 */
public record PlaceSnapshot(
    UUID placeId,
    String name,
    List<String> categories,
    Double latitude,
    Double longitude,
    OpeningHours openingHours,
    Integer suggestedDurationMinutes,
    Photo photo,
    boolean missing,
    Instant refreshedAt) {
  public PlaceSnapshot {
    Objects.requireNonNull(placeId);
    Objects.requireNonNull(name);
    categories = categories == null ? List.of() : List.copyOf(categories);
    openingHours = openingHours == null ? OpeningHours.unknown() : openingHours;
  }

  public boolean hasPosition() {
    return latitude != null && longitude != null;
  }
}
