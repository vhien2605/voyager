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
}
