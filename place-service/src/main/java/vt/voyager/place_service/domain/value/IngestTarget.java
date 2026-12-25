package vt.voyager.place_service.domain.value;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Province có thể nạp: relation ranh giới OSM của nó và relation của từng Destination (ADR-011).
 */
public record IngestTarget(String province, long relationId, Map<String, List<Long>> destinations) {
  public IngestTarget {
    Objects.requireNonNull(province);
    destinations = Map.copyOf(destinations);
  }
}
