package vt.voyager.community_service.domain.value;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Chữ gõ sau {@code @} để lọc người gợi ý; rỗng là lấy tất cả. So không kể hoa thường và dấu. */
public record PeopleQuery(String value) {
  private static final int MAX = 100;
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");

  public static PeopleQuery of(String q) {
    var value = q == null ? "" : q.strip();
    if (value.codePointCount(0, value.length()) > MAX) {
      // Không đưa chữ đã gõ vào lỗi.
      throw new InvalidFieldException("q");
    }
    return new PeopleQuery(value);
  }

  public boolean matches(Person person) {
    var wanted = fold(value);
    return contains(person.displayName(), wanted) || contains(person.username(), wanted);
  }

  private static boolean contains(String text, String wanted) {
    return text != null && fold(text).contains(wanted);
  }

  private static String fold(String text) {
    return MARKS
        .matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
        .replaceAll("")
        .toLowerCase(Locale.ROOT)
        .replace('đ', 'd');
  }
}
