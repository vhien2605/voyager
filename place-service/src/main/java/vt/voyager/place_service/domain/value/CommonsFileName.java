package vt.voyager.place_service.domain.value;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Tên file Commons đã chuẩn hoá (RULE-10): giải mã URL, {@code _} thành khoảng trắng, bỏ tiền tố
 * {@code File:}, 1–240 ký tự, đuôi jpg/jpeg/png/webp, không chứa ký tự cấm của tiêu đề MediaWiki.
 * {@code title} không có tiền tố; {@link #pageTitle()} có.
 */
public record CommonsFileName(String title) {
  static final int MAX_LENGTH = 240;
  private static final Pattern FORBIDDEN = Pattern.compile("[|#<>\\[\\]{}\\p{Cntrl}]");
  private static final Pattern EXTENSION = Pattern.compile("(?i).+\\.(jpe?g|png|webp)");
  private static final Pattern FILE_PREFIX = Pattern.compile("(?i)^file:");

  public static Optional<CommonsFileName> parse(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    String value;
    try {
      value = URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
    value = value.replace('_', ' ').strip();
    value = FILE_PREFIX.matcher(value).replaceFirst("").strip();
    if (value.isEmpty()
        || value.length() > MAX_LENGTH
        || value.toLowerCase(Locale.ROOT).startsWith("category:")
        || FORBIDDEN.matcher(value).find()
        || !EXTENSION.matcher(value).matches()) {
      return Optional.empty();
    }
    return Optional.of(new CommonsFileName(value));
  }

  private static final Pattern COMMONS_PAGE = Pattern.compile("^https://commons\\.wikimedia\\.org/wiki/(File:[^?#]+)$");
  private static final Pattern UPLOAD =
      Pattern.compile("^https://upload\\.wikimedia\\.org/wikipedia/commons/(?:thumb/)?[0-9a-f]/[0-9a-f]{2}/([^/?#]+)(?:/[^/?#]+)?$");
  private static final Pattern FILE_PATH =
      Pattern.compile("^https?://commons\\.wikimedia\\.org/wiki/Special:FilePath/([^?#]+)$");

  /**
   * Tên file từ thẻ OSM (ADR-020): {@code wikimedia_commons=File:…} trước, rồi {@code image} là URL
   * trang file hoặc URL ảnh trên {@code upload.wikimedia.org/wikipedia/commons}.
   */
  public static Optional<CommonsFileName> fromOsmTags(Map<String, String> tags) {
    String commons = tags.get("wikimedia_commons");
    if (commons != null && FILE_PREFIX.matcher(commons.strip()).find()) {
      Optional<CommonsFileName> name = parse(commons);
      if (name.isPresent()) {
        return name;
      }
    }
    String image = tags.get("image");
    if (image == null) {
      return Optional.empty();
    }
    String url = image.strip();
    var page = COMMONS_PAGE.matcher(url);
    if (page.matches()) {
      return parse(page.group(1));
    }
    var upload = UPLOAD.matcher(url);
    return upload.matches() ? parse(upload.group(1)) : Optional.empty();
  }

  /** Tên file từ giá trị P18 của WDQS: {@code http(s)://commons.wikimedia.org/wiki/Special:FilePath/<tên>}. */
  public static Optional<CommonsFileName> fromWikidataUrl(String url) {
    if (url == null) {
      return Optional.empty();
    }
    var m = FILE_PATH.matcher(url.strip());
    return m.matches() ? parse(m.group(1)) : Optional.empty();
  }

  public String pageTitle() {
    return "File:" + title;
  }
}
