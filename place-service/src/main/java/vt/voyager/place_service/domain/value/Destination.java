package vt.voyager.place_service.domain.value;

import java.util.List;
import java.util.Objects;

/** Khu du lịch nằm trong đúng một Province, có ranh giới là các relation OSM cấp xã/phường. */
public record Destination(
    DestinationCode code, String label, ProvinceCode province, List<Long> osmRelationIds) {
  public Destination {
    Objects.requireNonNull(code);
    Objects.requireNonNull(label);
    Objects.requireNonNull(province);
    osmRelationIds = List.copyOf(osmRelationIds);
  }
}
