package vt.voyager.messaging_service.domain.value;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;
import vt.voyager.messaging_service.domain.exception.InvalidFieldException;

/** Từ khoá đã bỏ khoảng trắng hai đầu; so khớp không kể hoa thường và dấu. */
public record SearchTerm(String value) {
  private static final int MIN_FOLDED = 2;
  private static final int MAX = 100;
  private static final int SNIPPET = 160;
  /** Số điểm mã đứng trước chỗ trùng trong đoạn trích. */
  private static final int LEAD = 40;

  private static final String CUT = "…";
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");

  public static SearchTerm of(String q) {
    String value = q == null ? "" : q.strip();
    if (value.codePointCount(0, value.length()) > MAX
        || PlainText.hasNul(value)
        || PlainText.hasHalfSurrogate(value)
        || fold(value).codePointCount(0, fold(value).length()) < MIN_FOLDED) {
      // Không đưa từ khoá vào lỗi.
      throw new InvalidFieldException("q");
    }
    return new SearchTerm(value);
  }

  public boolean matches(String text) {
    return text != null && fold(text).contains(fold(value));
  }

  /**
   * Tối đa 160 điểm mã quanh chỗ trùng đầu tiên, "…" ở đầu bị cắt. Database tìm thấy mà ở đây không
   * thấy (hai cách bỏ dấu lệch nhau) thì lấy đầu tin.
   */
  public String snippet(String text) {
    int[] points = text.codePoints().toArray();
    if (points.length <= SNIPPET) {
      return text;
    }
    // Bỏ dấu từng điểm mã để giữ được vị trí trong chữ gốc.
    var folded = new StringBuilder();
    var origin = new ArrayList<Integer>();
    for (int i = 0; i < points.length; i++) {
      String piece = fold(Character.toString(points[i]));
      folded.append(piece);
      for (int k = 0; k < piece.length(); k++) {
        origin.add(i);
      }
    }
    int at = folded.indexOf(fold(value));
    int from = at < 0 ? 0 : Math.max(0, origin.get(at) - LEAD);
    if (from == 0) {
      return new String(points, 0, SNIPPET - 1) + CUT;
    }
    if (from + SNIPPET - 1 >= points.length) {
      return CUT + new String(points, points.length - SNIPPET + 1, SNIPPET - 1);
    }
    return CUT + new String(points, from, SNIPPET - 2) + CUT;
  }

  private static String fold(String text) {
    return MARKS
        .matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
        .replaceAll("")
        .toLowerCase(Locale.ROOT)
        .replace('đ', 'd');
  }
}
