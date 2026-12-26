package vt.voyager.recommend_service.domain.value;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Chữ đã bỏ hoa thường và dấu; cùng cách với {@code SearchTerm} của messaging-service. */
public record FoldedText(String value) {
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");

  public static FoldedText of(String text) {
    return new FoldedText(
        MARKS
            .matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
            .replaceAll("")
            .toLowerCase(Locale.ROOT)
            .replace('đ', 'd'));
  }

  /** Số điểm mã. */
  public int length() {
    return value.codePointCount(0, value.length());
  }
}
