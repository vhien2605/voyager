package vt.voyager.trip_service.domain.port;

import java.util.Optional;
import vt.voyager.trip_service.domain.value.DestinationCode;
import vt.voyager.trip_service.domain.value.DestinationRef;

/**
 * Danh mục Province và Destination của place-service (ADR-030). Ném {@code
 * DependencyUnavailableException} khi không đọc được và chưa có bản lưu.
 */
public interface RegionDirectory {
  Optional<DestinationRef> find(DestinationCode code);
}
