package vt.voyager.place_service.domain.value;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Chọn các trường được ghi bằng dữ liệu OSM khi gộp vào Place có sẵn (RULE-01, RULE-20): trường
 * nguồn {@code SEED} có giá trị thì giữ; nguồn {@code OSM} thì ghi đè; nguồn {@code WIKIDATA} thì
 * OSM không ghi đè; trường trống thì điền. Candidate không có giá trị cho trường thì không ghi.
 */
public final class FieldMerge {
  private FieldMerge() {}

  /**
   * @param filled các trường Place hiện có giá trị
   * @param sources nguồn hiện tại của từng trường (vắng nghĩa là {@code SEED})
   * @param offered các trường candidate có giá trị
   */
  public static Set<PlaceField> fieldsToWrite(
      Set<PlaceField> filled, Map<PlaceField, DataSource> sources, Set<PlaceField> offered) {
    var result = EnumSet.noneOf(PlaceField.class);
    for (PlaceField field : offered) {
      if (field == PlaceField.DESCRIPTION) {
        continue; // OSM không cung cấp mô tả (ADR-016 lấy từ Wikidata).
      }
      DataSource source = sources.getOrDefault(field, DataSource.SEED);
      boolean write =
          switch (source) {
            case OSM -> true;
            case WIKIDATA -> false;
            case SEED -> !filled.contains(field);
          };
      if (write) {
        result.add(field);
      }
    }
    return result;
  }
}
