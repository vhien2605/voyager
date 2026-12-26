package vt.voyager.recommend_service.domain.value;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Bảng từ khoá chủ đề của {@code 03-design.md}. Chữ so cả dấu và trọn từ, bỏ các cụm loại trừ
 * trước; hashtag (đã bỏ dấu) so nguyên thẻ. Sửa bảng thì phải đọc lại toàn bộ bài.
 */
public final class TopicWords {
  private static final Pattern BETWEEN = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");

  private record Entry(
      PostTopic topic, List<String> words, Set<String> hashtags, List<String> excluded) {}

  private static final List<Entry> TABLE =
      List.of(
          entry(
              PostTopic.BEACH,
              "biển, bãi tắm, tắm nắng, lặn ngắm, san hô, hòn đảo, ra đảo, vịnh, lướt sóng",
              "bien, beach, dao, vinh",
              "biển số, biển báo, biển hiệu, biển quảng cáo"),
          entry(
              PostTopic.MOUNTAIN,
              "núi, leo núi, trekking, đèo, đỉnh núi, săn mây, cao nguyên, ruộng bậc thang, thác",
              "nui, trekking, sanmay, deo",
              "núi việc, núi bài tập"),
          entry(
              PostTopic.HISTORY,
              "lịch sử, di tích, phố cổ, cố đô, chùa, đền, lăng, bảo tàng, di sản, hoàng thành",
              "lichsu, ditich, phoco, chua, baotang",
              "lịch sử giao dịch, lịch sử tìm kiếm"),
          entry(
              PostTopic.FOOD,
              "ẩm thực, món ngon, quán ăn, phở, bún, bánh mì, hải sản, đặc sản, lẩu, ăn vặt",
              "amthuc, monngon, food, haisan, dacsan",
              ""),
          entry(
              PostTopic.CAFE,
              "cà phê, cafe, coffee, quán nước, trà sữa, bạc xỉu",
              "caphe, cafe, coffee",
              ""),
          entry(
              PostTopic.NIGHTLIFE,
              "quán bar, pub, chợ đêm, phố đi bộ, bia hơi, nhạc sống, về đêm",
              "nightlife, chodem, bar",
              ""),
          entry(
              PostTopic.SHOPPING,
              "mua sắm, chợ, trung tâm thương mại, quà lưu niệm, săn sale, shopping",
              "muasam, shopping",
              "chợ đêm"),
          entry(
              PostTopic.PHOTOGRAPHY,
              "chụp ảnh, chụp hình, nhiếp ảnh, sống ảo, góc chụp, máy ảnh, bộ ảnh",
              "chupanh, photography, songao",
              ""));

  private TopicWords() {}

  public static Set<PostTopic> topics(String text, Collection<String> hashtags) {
    String words = padded(text);
    var found = EnumSet.noneOf(PostTopic.class);
    for (var entry : TABLE) {
      if (!Collections.disjoint(entry.hashtags(), hashtags)
          || mentions(words, entry.excluded(), entry.words())) {
        found.add(entry.topic());
      }
    }
    return found;
  }

  private static boolean mentions(String text, List<String> excluded, List<String> words) {
    for (String phrase : excluded) {
      // Lặp: hai cụm liền nhau dùng chung khoảng trắng ở giữa.
      while (text.contains(phrase)) {
        text = text.replace(phrase, " | ");
      }
    }
    return words.stream().anyMatch(text::contains);
  }

  /** Các từ cách nhau và được bọc bởi một khoảng trắng, để so trọn từ bằng {@code contains}. */
  private static String padded(String text) {
    var composed = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    return " " + String.join(" ", BETWEEN.split(composed)) + " ";
  }

  private static Entry entry(PostTopic topic, String words, String hashtags, String excluded) {
    // Cụm loại trừ dài trước, để cụm ngắn không cắt mất một phần cụm dài.
    var longestFirst =
        phrases(excluded).stream()
            .sorted(Comparator.comparingInt(String::length).reversed())
            .toList();
    return new Entry(topic, phrases(words), Set.copyOf(list(hashtags)), longestFirst);
  }

  private static List<String> phrases(String listed) {
    return list(listed).stream().map(TopicWords::padded).toList();
  }

  private static List<String> list(String listed) {
    return listed.isEmpty() ? List.of() : Arrays.asList(listed.split(", "));
  }
}
