package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;
import vt.voyager.place_service.domain.value.Area;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;

/** Bất biến của Place và PlaceId (RULE-15, EC-010). */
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

  private static Place place(List<PlaceCategory> categories) {
    return new Place(
        ID, "Tên", "Mô tả", Area.HOI_AN, categories, "Địa chỉ", null, null, null,
        new OpeningHours(List.of()), LocalDate.of(2026, 12, 25), List.of());
  }
}
