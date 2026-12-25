package vt.voyager.place_service.domain.value;

import java.util.Map;
import java.util.Set;

/**
 * Trạng thái của một Place có sẵn mà {@link FieldMerge} cần: trường đang có giá trị, nguồn của
 * từng trường, các provider đã có ref.
 */
public record ExistingPlace(
    PlaceId id, Set<PlaceField> filled, Map<PlaceField, DataSource> sources, Set<String> providers) {
  public ExistingPlace {
    filled = Set.copyOf(filled);
    sources = Map.copyOf(sources);
    providers = Set.copyOf(providers);
  }
}
