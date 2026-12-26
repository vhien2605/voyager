package vt.voyager.place_service.domain.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.FieldMerge;
import vt.voyager.place_service.domain.value.PlaceField;

/** TC-009: seed có giá trị thì giữ, OSM ghi đè OSM, không ghi đè WIKIDATA (RULE-01, RULE-20). */
class FieldMergeTest {

  @Test
  void seedValuesAreKeptAndEmptyFieldsAreFilled() {
    // (a) Seed "Bánh mì Phượng": tên, mô tả, danh mục seed; chưa có toạ độ, giờ.
    var filled = EnumSet.of(PlaceField.NAME, PlaceField.DESCRIPTION, PlaceField.CATEGORIES);
    var offered =
        EnumSet.of(PlaceField.NAME, PlaceField.COORDINATES, PlaceField.OPENING_HOURS, PlaceField.CATEGORIES);
    assertThat(FieldMerge.fieldsToWrite(filled, Map.of(), offered))
        .containsExactlyInAnyOrder(PlaceField.COORDINATES, PlaceField.OPENING_HOURS);
  }

  @Test
  void osmValuesAreOverwritten() {
    // (b) Place INGEST, tên nguồn OSM "Cafe Cũ" → "Cafe Mới".
    var filled = EnumSet.of(PlaceField.NAME, PlaceField.COORDINATES);
    var sources = Map.of(PlaceField.NAME, DataSource.OSM, PlaceField.COORDINATES, DataSource.OSM);
    assertThat(FieldMerge.fieldsToWrite(filled, sources, EnumSet.of(PlaceField.NAME)))
        .containsExactly(PlaceField.NAME);
  }

  @Test
  void wikidataValuesAndDescriptionsAreNeverWrittenByOsm() {
    var filled = EnumSet.of(PlaceField.NAME);
    var sources = Map.of(PlaceField.NAME, DataSource.WIKIDATA);
    assertThat(
            FieldMerge.fieldsToWrite(
                filled, sources, EnumSet.of(PlaceField.NAME, PlaceField.DESCRIPTION)))
        .isEmpty();
  }

  @Test
  void fieldsNotOfferedAreNotWritten() {
    assertThat(FieldMerge.fieldsToWrite(EnumSet.noneOf(PlaceField.class), Map.of(), EnumSet.of(PlaceField.WEBSITE)))
        .containsExactly(PlaceField.WEBSITE);
    assertThat(FieldMerge.fieldsToWrite(EnumSet.noneOf(PlaceField.class), Map.of(), EnumSet.noneOf(PlaceField.class)))
        .isEmpty();
  }
}
