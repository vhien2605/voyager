package vt.voyager.recommend_service.domain.value;

import java.util.List;
import java.util.regex.Pattern;

/** Các từ khác nhau của một chữ, đã bỏ hoa thường và dấu; cùng cách tách với community-service. */
public record PostWords(List<String> words) {
  private static final Pattern MENTION = Pattern.compile("@\\[\\d{1,9}]");
  private static final Pattern BETWEEN = Pattern.compile("[^\\p{L}\\p{Nd}]+");
  private static final int LONGEST = 400;

  public static PostWords of(String text) {
    String folded = FoldedText.of(MENTION.matcher(text).replaceAll(" ")).value();
    return new PostWords(
        BETWEEN
            .splitAsStream(folded)
            .filter(it -> !it.isEmpty() && it.codePointCount(0, it.length()) <= LONGEST)
            .distinct()
            .toList());
  }
}
