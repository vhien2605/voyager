package vt.voyager.place_service.domain.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.OdblRecord;
import vt.voyager.place_service.domain.value.OpeningPeriod;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceField;
import vt.voyager.place_service.domain.value.PlaceId;

/** FR-013: một dòng ODbL chỉ mang trường có nguồn OSM. */
class OdblRecordTest {
  static final PlaceId ID = new PlaceId(UUID.fromString("7e570000-0000-4000-8000-0000000000d1"));
  static final List<OpeningPeriod> HOURS = List.of(new OpeningPeriod(1, LocalTime.of(7, 0), LocalTime.of(9, 0), false));

  private static OdblRecord with(Set<PlaceField> fields) {
    return new OdblRecord(
        ID, "node/1", fields, "Tên seed", "Địa chỉ seed", new Coordinates(16, 108), HOURS, "https://a.vn",
        List.of(PlaceCategory.CAFE));
  }

  @Test
  void hidesEveryFieldThatDidNotComeFromOsm() {
    var record = with(Set.of(PlaceField.COORDINATES));
    assertThat(record.coordinates()).isEqualTo(new Coordinates(16, 108));
    assertThat(record.name()).isNull();
    assertThat(record.address()).isNull();
    assertThat(record.website()).isNull();
    assertThat(record.openingHours()).isEmpty();
    assertThat(record.categories()).isEmpty();
  }

  @Test
  void keepsEveryOsmField() {
    var record =
        with(
            Set.of(
                PlaceField.NAME, PlaceField.ADDRESS, PlaceField.COORDINATES, PlaceField.OPENING_HOURS,
                PlaceField.WEBSITE, PlaceField.CATEGORIES));
    assertThat(record.name()).isEqualTo("Tên seed");
    assertThat(record.address()).isEqualTo("Địa chỉ seed");
    assertThat(record.website()).isEqualTo("https://a.vn");
    assertThat(record.openingHours()).isEqualTo(HOURS);
    assertThat(record.categories()).containsExactly(PlaceCategory.CAFE);
  }
}
