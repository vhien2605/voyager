package vt.voyager.place_service.domain.value;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Một dòng của ODbL Export (FR-013, ADR-013): Place, ref {@code OSM} và các trường có nguồn {@code
 * OSM}. Trường không thuộc {@code fields} luôn là {@code null} hoặc rỗng, nên không bao giờ lộ dữ
 * liệu seed hay Wikidata.
 */
public record OdblRecord(
    PlaceId placeId,
    String osmRef,
    Set<PlaceField> fields,
    String name,
    String address,
    Coordinates coordinates,
    List<OpeningPeriod> openingHours,
    String website,
    List<PlaceCategory> categories) {
  public OdblRecord {
    Objects.requireNonNull(placeId);
    Objects.requireNonNull(osmRef);
    fields = Set.copyOf(fields);
    name = fields.contains(PlaceField.NAME) ? name : null;
    address = fields.contains(PlaceField.ADDRESS) ? address : null;
    coordinates = fields.contains(PlaceField.COORDINATES) ? coordinates : null;
    openingHours = fields.contains(PlaceField.OPENING_HOURS) ? List.copyOf(openingHours) : List.of();
    website = fields.contains(PlaceField.WEBSITE) ? website : null;
    categories = fields.contains(PlaceField.CATEGORIES) ? List.copyOf(categories) : List.of();
  }
}
