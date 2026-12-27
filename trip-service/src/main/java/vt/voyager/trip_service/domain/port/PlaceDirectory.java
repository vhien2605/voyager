package vt.voyager.trip_service.domain.port;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;

/**
 * Danh mục Place của place-service (ADR-029). Place không tồn tại thì rỗng; service lỗi hoặc chậm
 * thì {@code DependencyUnavailableException}.
 */
public interface PlaceDirectory {
  Optional<PlaceSnapshot> find(UUID placeId);
}
