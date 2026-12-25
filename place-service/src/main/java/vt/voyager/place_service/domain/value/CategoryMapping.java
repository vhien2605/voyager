package vt.voyager.place_service.domain.value;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Ánh xạ thẻ OSM sang danh mục của Voyager (bảng ánh xạ của 03-design.md, RULE-15). */
public final class CategoryMapping {
  private static final Set<String> HOTELS = Set.of("hotel", "resort", "guest_house", "hostel");
  private static final Set<String> ENTERTAINMENT_TOURISM = Set.of("theme_park", "zoo");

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
        || "beach".equals(tags.get("natural"));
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
    return result;
  }
}
