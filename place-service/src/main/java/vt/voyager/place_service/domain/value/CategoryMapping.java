package vt.voyager.place_service.domain.value;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Ánh xạ thẻ OSM sang danh mục của Voyager: bảng của place-ingest (RULE 15) cộng bốn nhóm của
 * place-coverage (ADR-018).
 */
public final class CategoryMapping {
  private static final Set<String> HOTELS =
      Set.of("hotel", "resort", "guest_house", "hostel", "motel", "chalet", "alpine_hut");
  private static final Set<String> ENTERTAINMENT_TOURISM = Set.of("theme_park", "zoo");
  private static final Set<String> NATURAL =
      Set.of("peak", "volcano", "cave_entrance", "hot_spring", "valley", "saddle", "cape", "bay", "waterfall");
  private static final Set<String> NATURE_WATER = Set.of("lake", "reservoir");
  private static final Set<String> NATURE_PLACES = Set.of("island", "islet");
  private static final Set<String> VILLAGE_PLACES = Set.of("village", "hamlet", "neighbourhood");

  private CategoryMapping() {}

  /**
   * Thẻ cho biết phần tử có thể là POI (có ánh xạ hoặc không). Phần tử không có các khoá này bị
   * bỏ qua mà không đếm.
   */
  public static boolean looksLikePoi(Map<String, String> tags) {
    return tags.containsKey("amenity")
        || tags.containsKey("tourism")
        || tags.containsKey("historic")
        || tags.containsKey("leisure")
        || "beach".equals(tags.get("natural"))
        || isNature(tags)
        || in(VILLAGE_PLACES, tags.get("place"));
  }

  /** {@code Set.of} không nhận {@code contains(null)}. */
  private static boolean in(Set<String> values, String value) {
    return value != null && values.contains(value);
  }

  private static boolean isNature(Map<String, String> tags) {
    String natural = tags.get("natural");
    return in(NATURAL, natural)
        || ("water".equals(natural) && in(NATURE_WATER, tags.get("water")))
        || "waterfall".equals(tags.get("waterway"))
        || "yes".equals(tags.get("mountain_pass"))
        || in(NATURE_PLACES, tags.get("place"));
  }

  /** Tập danh mục; rỗng nghĩa là {@code NO_CATEGORY}. Thẻ có tiền tố {@code disused:}… không tính. */
  public static Set<PlaceCategory> categories(Map<String, String> tags) {
    var result = EnumSet.noneOf(PlaceCategory.class);
    String amenity = tags.get("amenity");
    String tourism = tags.get("tourism");
    String historic = tags.get("historic");
    if ("restaurant".equals(amenity) || "fast_food".equals(amenity)) {
      result.add(PlaceCategory.RESTAURANT);
    }
    if ("cafe".equals(amenity)) {
      result.add(PlaceCategory.CAFE);
    }
    if (tourism != null && HOTELS.contains(tourism)) {
      result.add(PlaceCategory.HOTEL);
    }
    if ("beach".equals(tags.get("natural"))) {
      result.add(PlaceCategory.BEACH);
    }
    boolean historicSignal = historic != null && !"no".equals(historic);
    if ("museum".equals(tourism) || "gallery".equals(tourism) || historicSignal) {
      result.add(PlaceCategory.CULTURE);
    }
    if ("place_of_worship".equals(amenity)
        && (tourism != null
            || tags.containsKey("heritage")
            || historicSignal
            || tags.containsKey("wikidata"))) {
      result.add(PlaceCategory.CULTURE);
    }
    if ("attraction".equals(tourism) || "viewpoint".equals(tourism)) {
      result.add(PlaceCategory.ATTRACTION);
    }
    if ((tourism != null && ENTERTAINMENT_TOURISM.contains(tourism))
        || "water_park".equals(tags.get("leisure"))
        || "theatre".equals(amenity)) {
      result.add(PlaceCategory.ENTERTAINMENT);
    }
    if (isNature(tags)) {
      result.add(PlaceCategory.NATURE);
    }
    if ("marketplace".equals(amenity)) {
      result.add(PlaceCategory.MARKET);
    }
    if (in(VILLAGE_PLACES, tags.get("place"))) {
      result.add(PlaceCategory.VILLAGE);
    }
    return result;
  }
}
