package vt.voyager.recommend_service.domain.value;

import java.nio.charset.StandardCharsets;
import vt.voyager.recommend_service.domain.exception.InvalidFieldException;

/** Từ khoá đã bỏ khoảng trắng hai đầu rồi bỏ dấu; từ 2 tới 100 ký tự. */
public record SearchTerm(FoldedText folded) {
  private static final int MIN_FOLDED = 2;
  private static final int MAX = 100;

  public static SearchTerm of(String q) {
    String value = q == null ? "" : q.strip();
    var folded = FoldedText.of(value);
    if (value.codePointCount(0, value.length()) > MAX
        || value.indexOf('\0') >= 0
        // Nửa cặp surrogate không mã hoá được sang UTF-8.
        || !StandardCharsets.UTF_8.newEncoder().canEncode(value)
        || folded.length() < MIN_FOLDED) {
      // Không đưa từ khoá vào lỗi.
      throw new InvalidFieldException("query");
    }
    return new SearchTerm(folded);
  }

  public int length() {
    return folded.length();
  }
}
