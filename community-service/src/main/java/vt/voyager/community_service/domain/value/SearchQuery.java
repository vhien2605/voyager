package vt.voyager.community_service.domain.value;

import java.util.List;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Từ khoá tìm bài: 2 đến 100 ký tự; chỉ 10 từ khác nhau đầu tiên được tính (N19). */
public record SearchQuery(List<String> words) {
  private static final int MIN_LENGTH = 2;
  private static final int MAX_LENGTH = 100;
  private static final int MAX_WORDS = 10;

  public static SearchQuery of(String q) {
    var typed = q == null ? "" : q.strip();
    int length = typed.codePointCount(0, typed.length());
    // codePoints() trả nguyên nửa cặp surrogate đứng một mình.
    boolean broken =
        typed.codePoints().anyMatch(it -> it == 0 || Character.getType(it) == Character.SURROGATE);
    var words = PostWords.of(typed).words();
    if (length < MIN_LENGTH || length > MAX_LENGTH || broken || words.isEmpty()) {
      // Không đưa từ khoá vào lỗi: từ khoá không được vào log.
      throw new InvalidFieldException("q");
    }
    return new SearchQuery(words.stream().limit(MAX_WORDS).toList());
  }
}
