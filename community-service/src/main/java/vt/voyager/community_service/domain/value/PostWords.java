package vt.voyager.community_service.domain.value;

import java.text.Normalizer;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** Các từ của một đoạn chữ, cách tách giống hệt recommend-service ({@code post-words.json}). */
public record PostWords(List<String> words) {
  private static final int MAX_LENGTH = 400;
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{Nd}]+");

  /** Bỏ mã nhắc tên, dấu và hoa thường; mỗi từ một lần, theo thứ tự gặp đầu tiên. */
  public static PostWords of(String text) {
    var decomposed = Normalizer.normalize(Mentions.withoutCodes(text), Normalizer.Form.NFD);
    var plain = MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT).replace('đ', 'd');
    return new PostWords(
        WORD.matcher(plain)
            .results()
            .map(MatchResult::group)
            .filter(it -> it.codePointCount(0, it.length()) <= MAX_LENGTH)
            .distinct()
            .toList());
  }

  public boolean containsAll(Collection<String> wanted) {
    return words.containsAll(wanted);
  }
}
