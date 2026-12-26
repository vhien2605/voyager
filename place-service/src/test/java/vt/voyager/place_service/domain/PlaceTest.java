package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;
import vt.voyager.place_service.domain.value.Region;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.PlacePhoto;
import vt.voyager.place_service.domain.value.ProviderReference;

/** Bất biến của Place và PlaceId (RULE-15, EC-010); điều kiện ảnh provider (TC-004). */
class PlaceTest {

  static final PlaceId ID = new PlaceId(UUID.fromString("7e570000-0000-4000-8000-0000000000a1"));

  @Test
  void categoriesAreSortedInDisplayOrder() {
    var place = place(List.of(PlaceCategory.HOTEL, PlaceCategory.ATTRACTION));

    assertThat(place.categories()).containsExactly(PlaceCategory.ATTRACTION, PlaceCategory.HOTEL);
  }

  @Test
  void placeWithoutCategoryIsRejected() {
    assertThatThrownBy(() -> place(List.of())).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void missingPlaceIdIsInvalid() {
    assertThatThrownBy(() -> PlaceId.parse(null))
        .isInstanceOf(InvalidPlaceInputException.class)
        .extracting(e -> ((InvalidPlaceInputException) e).code())
        .isEqualTo("INVALID_PLACE_ID");
  }

  @Test
  void placeIdPrintsAsCanonicalLowerCase() {
    assertThat(PlaceId.parse("7E570000-0000-4000-8000-0000000000A1")).hasToString(ID.toString());
  }

  /**
   * TC-004. {@code Place.photos} chỉ chứa ảnh STORED (repository lọc), nên "chỉ có ảnh FAILED"
   * là danh sách ảnh rỗng.
   */
  @ParameterizedTest(name = "{0}, ref GOOGLE {1}, ảnh {2} → {3}")
  @CsvSource({
    "CAFE, true, NONE, true",
    "HOTEL, true, NONE, true",
    "RESTAURANT, true, NONE, true",
    "BEACH, true, NONE, false",
    "CAFE, false, NONE, false",
    "CAFE, true, STORED, false",
    "CAFE, true, ONLY_FAILED, true",
  })
  void providerPhotosEligibility(
      PlaceCategory category, boolean googleRef, String photo, boolean expected) {
    var refs =
        googleRef ? List.of(new ProviderReference("GOOGLE", "ChIJ-test")) : List.<ProviderReference>of();
    var photos =
        photo.equals("STORED")
            ? List.of(
                new PlacePhoto(
                    UUID.randomUUID(), 0, "WIKIMEDIA_COMMONS", "https://commons/x", "A",
                    "CC-BY-4.0", "https://cc/by/4.0/", "t", "d"))
            : List.<PlacePhoto>of();

    var place = place(List.of(category), photos, refs);

    // Danh mục của place-explore; place-coverage cho cấu hình chọn tập này (FR-008).
    assertThat(place.providerPhotosEligible(EnumSet.of(PlaceCategory.HOTEL, PlaceCategory.RESTAURANT, PlaceCategory.CAFE)))
        .isEqualTo(expected);
    if (googleRef && !photo.equals("STORED")) {
      assertThat(place.providerPhotosEligible(EnumSet.allOf(PlaceCategory.class))).isTrue();
    }
    assertThat(place.externalId("GOOGLE")).isEqualTo(googleRef ? "ChIJ-test" : null);
  }

  private static Place place(List<PlaceCategory> categories) {
    return place(categories, List.of(), List.of());
  }

  private static Place place(
      List<PlaceCategory> categories, List<PlacePhoto> photos, List<ProviderReference> refs) {
    return new Place(
        ID, "Tên", "Mô tả", new Region("DA_NANG", "Thành phố Đà Nẵng", "HOI_AN", "Hội An"), categories, "Địa chỉ", null, null, null,
        new OpeningHours(List.of()), LocalDate.of(2026, 12, 25), photos, refs, null, List.of());
  }
}
