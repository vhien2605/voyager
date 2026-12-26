package vt.voyager.place_service.domain.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.IngestCandidate;
import vt.voyager.place_service.domain.value.OsmRef;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.SkipReason;

/** TC-005: chuẩn hoá candidate và ánh xạ danh mục (RULE-09, RULE-15…RULE-19, EC-006). */
class IngestCandidateTest {
  private static final OsmRef REF = new OsmRef(OsmRef.Type.NODE, 1);
  private static final Coordinates AT = new Coordinates(16.06, 108.22);

  private static IngestCandidate accepted(Map<String, String> tags) {
    var result = IngestCandidate.normalize(REF, tags, AT);
    assertThat(result).isInstanceOf(IngestCandidate.Accepted.class);
    return ((IngestCandidate.Accepted) result).candidate();
  }

  private static SkipReason skipped(Map<String, String> tags, Coordinates at) {
    var result = IngestCandidate.normalize(REF, tags, at);
    assertThat(result).isInstanceOf(IngestCandidate.Skipped.class);
    return ((IngestCandidate.Skipped) result).reason();
  }

  @Test
  void mapsCategoriesFromTags() {
    assertThat(accepted(Map.of("amenity", "cafe", "name", "Faifo Coffee")))
        .satisfies(c -> assertThat(c.categories()).containsExactly(PlaceCategory.CAFE))
        .satisfies(c -> assertThat(c.name()).isEqualTo("Faifo Coffee"));
    assertThat(accepted(Map.of("amenity", "restaurant", "tourism", "hotel", "name", "X")).categories())
        .containsExactlyInAnyOrder(PlaceCategory.HOTEL, PlaceCategory.RESTAURANT);
    assertThat(accepted(Map.of("amenity", "fast_food", "name", "Y")).categories())
        .containsExactly(PlaceCategory.RESTAURANT);
    assertThat(accepted(Map.of("tourism", "guest_house", "name", "Z")).categories())
        .containsExactly(PlaceCategory.HOTEL);
    assertThat(accepted(Map.of("amenity", "place_of_worship", "heritage", "2", "name", "Chùa A")).categories())
        .containsExactly(PlaceCategory.CULTURE);
    assertThat(accepted(Map.of("leisure", "water_park", "name", "W")).categories())
        .containsExactly(PlaceCategory.ENTERTAINMENT);
  }

  @Test
  void skipsWhatHasNoCategoryOrNoName() {
    assertThat(skipped(Map.of("amenity", "place_of_worship", "name", "Chùa A"), AT))
        .isEqualTo(SkipReason.NO_CATEGORY);
    assertThat(skipped(Map.of("historic", "no", "name", "H"), AT)).isEqualTo(SkipReason.NO_CATEGORY);
    assertThat(skipped(Map.of("disused:amenity", "cafe", "name", "D"), AT))
        .isEqualTo(SkipReason.NO_CATEGORY);
    assertThat(skipped(Map.of("amenity", "cafe"), AT)).isEqualTo(SkipReason.NO_NAME);
    assertThat(skipped(Map.of("amenity", "cafe", "name", " \u0007 "), AT)).isEqualTo(SkipReason.NO_NAME);
  }

  @Test
  void cleansTheName() {
    assertThat(
            accepted(Map.of("name:vi", "Bánh mì Phượng", "name", "Banh Mi Phuong", "amenity", "restaurant"))
                .name())
        .isEqualTo("Bánh mì Phượng");
    assertThat(accepted(Map.of("name", "A\u0007  B", "amenity", "cafe")).name()).isEqualTo("A B");
    assertThat(skipped(Map.of("name", "x".repeat(201), "amenity", "cafe"), AT))
        .isEqualTo(SkipReason.INVALID_DATA);
    assertThat(accepted(Map.of("name", "x".repeat(200), "amenity", "cafe")).name()).hasSize(200);
  }

  @ParameterizedTest
  @CsvSource(
      nullValues = "NULL",
      value = {
        "website, javascript:alert(1), NULL",
        "website, https://a.vn, https://a.vn",
        "contact:website, http://b.vn, http://b.vn",
        "website, 'https://a.vn/x y', NULL",
        "website, ftp://a.vn, NULL"
      })
  void acceptsOnlyHttpWebsites(String key, String value, String expected) {
    assertThat(accepted(Map.of("amenity", "cafe", "name", "C", key, value)).website())
        .isEqualTo(expected);
  }

  @Test
  void rejectsOverlongOrControlCharacterWebsites() {
    assertThat(accepted(Map.of("amenity", "cafe", "name", "C", "website", "https://a.vn/" + "x".repeat(500))).website())
        .isNull();
    assertThat(accepted(Map.of("amenity", "cafe", "name", "C", "website", "https://a.vn/\u0007")).website())
        .isNull();
  }

  @Test
  void buildsTheAddress() {
    assertThat(
            accepted(
                    Map.of(
                        "amenity", "cafe", "name", "C", "addr:housenumber", "12", "addr:street",
                        "Trần Phú", "addr:subdistrict", "Hải Châu"))
                .address())
        .isEqualTo("12 Trần Phú, Hải Châu");
    assertThat(accepted(Map.of("amenity", "cafe", "name", "C", "addr:full", "1 Bạch Đằng")).address())
        .isEqualTo("1 Bạch Đằng");
    assertThat(accepted(Map.of("amenity", "cafe", "name", "C", "addr:street", "Lê Lợi")).address())
        .isEqualTo("Lê Lợi");
    assertThat(accepted(Map.of("amenity", "cafe", "name", "C", "addr:quarter", "Minh An")).address())
        .isEqualTo("Minh An");
    assertThat(accepted(Map.of("amenity", "cafe", "name", "C", "addr:full", "y".repeat(301))).address())
        .isNull();
    assertThat(accepted(Map.of("amenity", "cafe", "name", "C")).address()).isNull();
  }

  @ParameterizedTest
  @CsvSource(nullValues = "NULL", value = {"Q12x, NULL", "Q0, NULL", "Q1091054, Q1091054"})
  void acceptsOnlyWellFormedWikidataIds(String raw, String expected) {
    assertThat(accepted(Map.of("amenity", "cafe", "name", "C", "wikidata", raw)).wikidata())
        .isEqualTo(expected);
  }

  @Test
  void wayCoordinatesAreTheAverageOfKnownNodes() {
    assertThat(IngestCandidate.average(List.of(new Coordinates(16, 108))))
        .isEqualTo(new Coordinates(16, 108));
    assertThat(IngestCandidate.average(List.of(new Coordinates(16, 108), new Coordinates(16.2, 108.2))))
        .satisfies(c -> assertThat(c.latitude()).isCloseTo(16.1, org.assertj.core.data.Offset.offset(1e-9)));
    assertThat(IngestCandidate.average(List.of())).isNull();
    assertThat(skipped(Map.of("amenity", "cafe", "name", "C"), null)).isEqualTo(SkipReason.INVALID_DATA);
  }

  @Test
  void invalidCoordinatesAreInvalidData() {
    assertThat(skipped(Map.of("amenity", "cafe", "name", "C"), new Coordinates(91, 0)))
        .isEqualTo(SkipReason.INVALID_DATA);
    assertThat(skipped(Map.of("amenity", "cafe", "name", "C"), new Coordinates(-91, 0)))
        .isEqualTo(SkipReason.INVALID_DATA);
    assertThat(skipped(Map.of("amenity", "cafe", "name", "C"), new Coordinates(0, 181)))
        .isEqualTo(SkipReason.INVALID_DATA);
    assertThat(skipped(Map.of("amenity", "cafe", "name", "C"), new Coordinates(0, -181)))
        .isEqualTo(SkipReason.INVALID_DATA);
  }

  @Test
  void keepsTheRawOpeningHoursAndAssignsTheDestinationLater() {
    var candidate = accepted(Map.of("amenity", "cafe", "name", "C", "opening_hours", " 08:00-22:00 "));
    assertThat(candidate.openingHoursRaw()).isEqualTo("08:00-22:00");
    assertThat(candidate.destinationCode()).isNull();
    assertThat(candidate.withDestination("HOI_AN").destinationCode()).isEqualTo("HOI_AN");
    assertThat(candidate.categories()).isEqualTo(Set.of(PlaceCategory.CAFE));
  }
}
