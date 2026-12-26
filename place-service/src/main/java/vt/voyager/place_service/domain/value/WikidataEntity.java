package vt.voyager.place_service.domain.value;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * Nhãn, mô tả tiếng Việt, mọi ảnh P18 (place-coverage ADR-020) và category Commons P373 (ADR-024,
 * có thể {@code null}) của một mục Wikidata. Dữ liệu ngoài không tin cậy (RULE-09): bỏ ký tự
 * điều khiển, cắt khoảng trắng, cắt độ dài theo cột của {@code places}; chuỗi rỗng thành {@code
 * null}.
 */
public record WikidataEntity(
    String labelVi, String descriptionVi, List<CommonsFileName> imageFiles, CommonsCategoryName commonsCategory) {
  static final int MAX_LABEL = 200;
  static final int MAX_DESCRIPTION = 2_000;

  public WikidataEntity {
    labelVi = clean(labelVi, MAX_LABEL);
    descriptionVi = clean(descriptionVi, MAX_DESCRIPTION);
    imageFiles = imageFiles == null ? List.of() : List.copyOf(new LinkedHashSet<>(imageFiles));
  }

  public WikidataEntity(String labelVi, String descriptionVi, List<CommonsFileName> imageFiles) {
    this(labelVi, descriptionVi, imageFiles, null);
  }

  public WikidataEntity(String labelVi, String descriptionVi) {
    this(labelVi, descriptionVi, List.of(), null);
  }

  /** Không có nhãn, mô tả, ảnh hay category nào dùng được. */
  public boolean isEmpty() {
    return labelVi == null && descriptionVi == null && imageFiles.isEmpty() && commonsCategory == null;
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
