package vt.voyager.trip_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.trip_service.domain.value.ItinerarySnapshot;
import vt.voyager.trip_service.domain.value.ItineraryVersion;
import vt.voyager.trip_service.domain.value.VersionKind;

/** Itinerary Version của một Trip (FR-014). */
public interface VersionRepository {
  int MAX_VERSIONS = 50;

  /** Mới trước. */
  List<ItineraryVersion> list(UUID tripId);

  Optional<ItinerarySnapshot> snapshot(UUID tripId, int number);

  /**
   * Thêm bản {@code max + 1} rồi bỏ các bản cũ nhất để còn {@link #MAX_VERSIONS} (RULE-22). Gọi
   * sau khi đã tăng Revision của Trip trong cùng transaction (dòng Trip đang bị khoá).
   */
  ItineraryVersion add(
      UUID tripId,
      VersionKind kind,
      String note,
      UUID by,
      Instant at,
      ItinerarySnapshot snapshot);
}
