package vt.voyager.community_service.domain.value;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Luật thẻ của FR-021, cùng cách tách với trình duyệt ({@code utils/richText.ts}). */
public final class Hashtags {
  private static final int MAX_PER_POST = 30;
  private static final int MIN_LENGTH = 2;
  private static final int MAX_LENGTH = 50;

  /** Chữ, số, gạch dưới; dấu tổ hợp đi cùng chữ để dạng tách dấu không đứt đôi. */
  private static final String WORD = "[\\p{L}\\p{M}\\p{Nd}_]";

  private static final Pattern TAG = Pattern.compile("(?<!" + WORD + ")#(" + WORD + "+)");
  private static final Pattern WHOLE = Pattern.compile(WORD + "+");
  private static final Pattern LETTER = Pattern.compile("\\p{L}");
  private static final Pattern MARKS = Pattern.compile("\\p{M}");

  private Hashtags() {}

  /**
   * Các thẻ khác nhau của một bài, đã bỏ hoa thường và dấu.
   *
   * @throws InvalidFieldException khi quá 30 thẻ
   */
  public static Set<String> of(String text) {
    var tags = all(text);
    if (tags.size() > MAX_PER_POST) {
      throw new InvalidFieldException("text");
    }
    return tags;
  }

  /** Như {@link #of} nhưng không xét giới hạn: cho chữ đã lưu. */
  public static Set<String> all(String text) {
    var tags = new LinkedHashSet<String>();
    if (text != null) {
      var found = TAG.matcher(text);
      while (found.find()) {
        if (isTag(found.group(1))) {
          tags.add(fold(found.group(1)));
        }
      }
    }
    return tags;
  }

  /** Đầu thẻ đã gõ, có hay không có {@code #}; rỗng khi không thẻ nào bắt đầu như vậy được. */
  public static Optional<String> prefix(String typed) {
    var word = typed.startsWith("#") ? typed.substring(1) : typed;
    var composed = Normalizer.normalize(word, Normalizer.Form.NFC);
    return WHOLE.matcher(word).matches()
            && composed.codePointCount(0, composed.length()) <= MAX_LENGTH
        ? Optional.of(fold(word))
        : Optional.empty();
  }

  /** Thẻ cần tìm, không kèm {@code #}. */
  public static String searched(String tag) {
    if (tag == null || !WHOLE.matcher(tag).matches() || !isTag(tag)) {
      // Không đưa thẻ vào lỗi: thẻ không được vào log.
      throw new InvalidFieldException("tag");
    }
    return fold(tag);
  }

  private static boolean isTag(String word) {
    var composed = Normalizer.normalize(word, Normalizer.Form.NFC);
    int length = composed.codePointCount(0, composed.length());
    return length >= MIN_LENGTH && length <= MAX_LENGTH && LETTER.matcher(composed).find();
  }

  private static String fold(String word) {
    var plain = MARKS.matcher(Normalizer.normalize(word, Normalizer.Form.NFD)).replaceAll("");
    return plain.toLowerCase(Locale.ROOT).replace('đ', 'd');
  }
}
