package vt.voyager.place_service.domain.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.CategoryMapping;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-005: bảng ánh xạ thẻ → danh mục của 03-design.md (RULE-15). */
class CategoryMappingTest {

  @Test
  void mapsEveryRowOfTheDesignTable() {
    assertThat(CategoryMapping.categories(Map.of("natural", "beach"))).containsExactly(PlaceCategory.BEACH);
    assertThat(CategoryMapping.categories(Map.of("tourism", "museum"))).containsExactly(PlaceCategory.CULTURE);
    assertThat(CategoryMapping.categories(Map.of("tourism", "gallery"))).containsExactly(PlaceCategory.CULTURE);
    assertThat(CategoryMapping.categories(Map.of("historic", "temple"))).containsExactly(PlaceCategory.CULTURE);
    assertThat(CategoryMapping.categories(Map.of("tourism", "viewpoint"))).containsExactly(PlaceCategory.ATTRACTION);
    assertThat(CategoryMapping.categories(Map.of("tourism", "theme_park"))).containsExactly(PlaceCategory.ENTERTAINMENT);
    assertThat(CategoryMapping.categories(Map.of("tourism", "zoo"))).containsExactly(PlaceCategory.ENTERTAINMENT);
    assertThat(CategoryMapping.categories(Map.of("amenity", "theatre"))).containsExactly(PlaceCategory.ENTERTAINMENT);
    assertThat(CategoryMapping.categories(Map.of("tourism", "hostel"))).containsExactly(PlaceCategory.HOTEL);
    assertThat(CategoryMapping.categories(Map.of("tourism", "resort"))).containsExactly(PlaceCategory.HOTEL);
    assertThat(CategoryMapping.categories(Map.of("tourism", "information"))).isEmpty();
  }

  @Test
  void placeOfWorshipNeedsAnExtraSignal() {
    assertThat(CategoryMapping.categories(Map.of("amenity", "place_of_worship"))).isEmpty();
    assertThat(CategoryMapping.categories(Map.of("amenity", "place_of_worship", "tourism", "yes")))
        .containsExactly(PlaceCategory.CULTURE);
    assertThat(CategoryMapping.categories(Map.of("amenity", "place_of_worship", "historic", "yes")))
        .containsExactly(PlaceCategory.CULTURE);
    assertThat(CategoryMapping.categories(Map.of("amenity", "place_of_worship", "historic", "no")))
        .isEmpty();
    assertThat(CategoryMapping.categories(Map.of("amenity", "place_of_worship", "wikidata", "Q1")))
        .containsExactly(PlaceCategory.CULTURE);
  }

  @Test
  void looksLikePoiOnlyForPoiKeys() {
    assertThat(CategoryMapping.looksLikePoi(Map.of("amenity", "bench"))).isTrue();
    assertThat(CategoryMapping.looksLikePoi(Map.of("tourism", "x"))).isTrue();
    assertThat(CategoryMapping.looksLikePoi(Map.of("historic", "x"))).isTrue();
    assertThat(CategoryMapping.looksLikePoi(Map.of("leisure", "park"))).isTrue();
    assertThat(CategoryMapping.looksLikePoi(Map.of("natural", "beach"))).isTrue();
    assertThat(CategoryMapping.looksLikePoi(Map.of("natural", "tree"))).isFalse();
    assertThat(CategoryMapping.looksLikePoi(Map.of("highway", "primary"))).isFalse();
  }

  /** TC-001 (place-coverage): bốn nhóm thẻ mới, ADR-018. */
  @Test
  void coverageGroupsMapToNewCategories() {
    for (String place : new String[] {"neighbourhood", "village", "hamlet"}) {
      assertPoi(Map.of("place", place), PlaceCategory.VILLAGE);
    }
    for (String natural :
        new String[] {
          "peak", "volcano", "cave_entrance", "hot_spring", "valley", "saddle", "cape", "bay", "waterfall"
        }) {
      assertPoi(Map.of("natural", natural), PlaceCategory.NATURE);
    }
    assertPoi(Map.of("waterway", "waterfall"), PlaceCategory.NATURE);
    assertPoi(Map.of("mountain_pass", "yes"), PlaceCategory.NATURE);
    assertPoi(Map.of("place", "island"), PlaceCategory.NATURE);
    assertPoi(Map.of("place", "islet"), PlaceCategory.NATURE);
    assertPoi(Map.of("natural", "water", "water", "lake"), PlaceCategory.NATURE);
    assertPoi(Map.of("natural", "water", "water", "reservoir"), PlaceCategory.NATURE);
    assertPoi(Map.of("amenity", "marketplace"), PlaceCategory.MARKET);
    assertPoi(
        Map.of("amenity", "marketplace", "tourism", "attraction"),
        PlaceCategory.MARKET,
        PlaceCategory.ATTRACTION);
    for (String tourism : new String[] {"motel", "chalet", "alpine_hut"}) {
      assertPoi(Map.of("tourism", tourism), PlaceCategory.HOTEL);
    }
    assertPoi(Map.of("natural", "beach"), PlaceCategory.BEACH);
    assertPoi(Map.of("amenity", "cafe"), PlaceCategory.CAFE);
  }

  /** TC-001: thẻ gần giống nhưng không phải POI. */
  @Test
  void coverageNonPoiTags() {
    for (Map<String, String> tags :
        java.util.List.of(
            Map.of("place", "town"),
            Map.of("place", "city"),
            Map.of("place", "suburb"),
            Map.of("place", "locality"),
            Map.of("place", "square"),
            Map.of("natural", "water"),
            Map.of("natural", "water", "water", "river"),
            Map.of("natural", "tree"),
            Map.of("mountain_pass", "no"),
            Map.of("waterway", "river"))) {
      assertThat(CategoryMapping.looksLikePoi(tags)).as(tags.toString()).isFalse();
      assertThat(CategoryMapping.categories(tags)).as(tags.toString()).isEmpty();
    }
  }

  private static void assertPoi(Map<String, String> tags, PlaceCategory... expected) {
    assertThat(CategoryMapping.looksLikePoi(tags)).as(tags.toString()).isTrue();
    assertThat(CategoryMapping.categories(tags)).as(tags.toString()).containsExactlyInAnyOrder(expected);
  }
}
