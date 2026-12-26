package vt.voyager.place_service.domain.value;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * Nhãn, mô tả tiếng Việt và mọi ảnh P18 (place-coverage ADR-020) của một mục Wikidata. Dữ liệu ngoài không tin cậy (RULE-09): bỏ ký tự
 * điều khiển, cắt khoảng trắng, cắt độ dài theo cột của {@code places}; chuỗi rỗng thành {@code
 * null}.
 */
public record WikidataEntity(String labelVi, String descriptionVi, List<CommonsFileName> imageFiles) {
  static final int MAX_LABEL = 200;
  static final int MAX_DESCRIPTION = 2_000;

  public WikidataEntity {
    labelVi = clean(labelVi, MAX_LABEL);
    descriptionVi = clean(descriptionVi, MAX_DESCRIPTION);
    imageFiles = imageFiles == null ? List.of() : List.copyOf(new LinkedHashSet<>(imageFiles));
  }

  public WikidataEntity(String labelVi, String descriptionVi) {
    this(labelVi, descriptionVi, List.of());
  }

  /** Không có nhãn, mô tả hay ảnh nào dùng được. */
  public boolean isEmpty() {
    return labelVi == null && descriptionVi == null && imageFiles.isEmpty();
  }

  private static String clean(String raw, int max) {
    if (raw == null) {
      return null;
    }
    String text = raw.replaceAll("\\p{Cntrl}", " ").strip();
    if (text.isEmpty()) {
      return null;
    }
    return text.length() <= max ? text : text.substring(0, max).strip();
  }
}
