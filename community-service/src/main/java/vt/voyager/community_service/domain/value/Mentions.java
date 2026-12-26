package vt.voyager.community_service.domain.value;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

/**
 * Luật nhắc tên của FR-022 (ADR-007), dùng cho chữ của cả bài lẫn bình luận. Ai đủ điều kiện được
 * nhắc do người gọi quyết.
 */
public final class Mentions {
  private static final int MAX_PEOPLE = 20;
  private static final int MAX_NUMBER = 999_999_999;
  private static final Pattern TOKEN = Pattern.compile("@\\[(\\d{1,9})]");

  private Mentions() {}

  /**
   * Những người mới trong yêu cầu, còn phải xét điều kiện. Số đã lưu và còn trong chữ giữ người
   * cũ; số không có trong chữ bị bỏ qua.
   *
   * @throws InvalidFieldException mục hỏng, hai số cho một người, hoặc quá 20 người
   */
  public static List<Mention> fresh(String text, List<Mention> saved, List<Mention> requested) {
    var sent = new LinkedHashMap<Integer, UserId>();
    for (var it : requested == null ? List.<Mention>of() : requested) {
      if (it == null || it.user() == null || it.number() < 1 || it.number() > MAX_NUMBER) {
        throw invalid();
      }
      var other = sent.put(it.number(), it.user());
      if (other != null && !other.equals(it.user())) {
        throw invalid();
      }
    }
    var numbers = numbers(text);
    var people = new HashSet<UserId>();
    for (var it : saved) {
      if (numbers.contains(it.number())) {
        sent.remove(it.number());
        people.add(it.user());
      }
    }
    sent.keySet().retainAll(numbers);
    for (var user : sent.values()) {
      if (!people.add(user)) {
        throw invalid();
      }
    }
    if (people.size() > MAX_PEOPLE) {
      throw invalid();
    }
    return sent.entrySet().stream().map(it -> new Mention(it.getKey(), it.getValue())).toList();
  }

  /**
   * @param fresh kết quả của {@link #fresh}
   * @param plain người không được nhắc trong số đó, kèm chữ thay vào chỗ của họ
   */
  public static MarkedText apply(
      String text, List<Mention> saved, List<Mention> fresh, Map<UserId, String> plain) {
    if (text == null) {
      return new MarkedText(null, null, List.of(), Set.of());
    }
    var numbers = numbers(text);
    var kept = new ArrayList<>(saved.stream().filter(it -> numbers.contains(it.number())).toList());
    var names = new HashMap<Integer, String>();
    var added = new LinkedHashSet<UserId>();
    var known = saved.stream().map(Mention::user).toList();
    for (var it : fresh) {
      var name = plain.get(it.user());
      if (name != null) {
        names.put(it.number(), name);
        continue;
      }
      kept.add(it);
      if (!known.contains(it.user())) {
        added.add(it.user());
      }
    }
    var stored = replace(text, found -> names.get(number(found)));
    var accepted = kept.stream().map(Mention::number).collect(Collectors.toSet());
    var counted = replace(stored, found -> accepted.contains(number(found)) ? "@" : null);
    return new MarkedText(stored, counted, List.copyOf(kept), added);
  }

  /** Chữ để tìm: mỗi mã nhắc tên thành một khoảng trắng. */
  public static String withoutCodes(String text) {
    return TOKEN.matcher(text).replaceAll(" ");
  }

  /** Trong những người mới được nhắc ở một bài, ai được báo: chỉ người xem được bài. */
  public static Set<UserId> toNotify(Post post, Viewer author, Set<UserId> added) {
    var people = new LinkedHashSet<UserId>();
    for (var it : added) {
      if (it.equals(post.authorId()) || author.circle().blocked().contains(it)) {
        continue;
      }
      // Bạn bè và chặn là hai chiều, nên Circle của người đăng đủ để xét luật cho người nhận.
      var friends =
          author.circle().friends().contains(it) ? Set.of(post.authorId()) : Set.<UserId>of();
      var recipient = new Viewer(it, new Circle(friends, Set.of(), Set.of()), false);
      if (recipient.access(post, true, false) == Access.FULL) {
        people.add(it);
      }
    }
    return people;
  }

  private static Set<Integer> numbers(String text) {
    var numbers = new HashSet<Integer>();
    if (text != null) {
      TOKEN.matcher(text).results().forEach(it -> numbers.add(number(it)));
    }
    return numbers;
  }

  private static int number(MatchResult found) {
    return Integer.parseInt(found.group(1));
  }

  /** Thay từng {@code @[n]} một lượt; trả null là giữ nguyên. */
  private static String replace(String text, Function<MatchResult, String> with) {
    return TOKEN
        .matcher(text)
        .replaceAll(
            found -> {
              var value = with.apply(found);
              return Matcher.quoteReplacement(value == null ? found.group() : value);
            });
  }

  private static InvalidFieldException invalid() {
    return new InvalidFieldException("mentions");
  }
}
