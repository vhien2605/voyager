package vt.voyager.place_service.domain.value;

/**
 * Nhãn và mô tả tiếng Việt của một mục Wikidata. Dữ liệu ngoài không tin cậy (RULE-09): bỏ ký tự
 * điều khiển, cắt khoảng trắng, cắt độ dài theo cột của {@code places}; chuỗi rỗng thành {@code
 * null}.
 */
public record WikidataEntity(String labelVi, String descriptionVi) {
  static final int MAX_LABEL = 200;
  static final int MAX_DESCRIPTION = 2_000;

  public WikidataEntity {
    labelVi = clean(labelVi, MAX_LABEL);
    descriptionVi = clean(descriptionVi, MAX_DESCRIPTION);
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
