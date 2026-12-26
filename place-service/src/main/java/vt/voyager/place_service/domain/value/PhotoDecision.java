package vt.voyager.place_service.domain.value;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Quyết định dùng một file Commons làm ảnh của Place hay không (ADR-019, RULE-11…RULE-15). Thứ tự
 * kiểm: tồn tại, MIME, giấy phép, tác giả, host, trùng, vị trí và giới hạn.
 */
public sealed interface PhotoDecision {
  int AUTHOR_MAX = 200;
  int DISPLAY_WIDTH = 1280;
  int FIRST_CURATED_FALLBACK = 3;
  int FIRST_AUTOMATIC = 10;
  Set<String> MIME = Set.of("image/jpeg", "image/png", "image/webp");

  record Accept(NewPhoto photo) implements PhotoDecision {}

  record Reject(RejectReason reason) implements PhotoDecision {}

  static PhotoDecision decide(
      CommonsFile file,
      List<ExistingPhoto> existing,
      PhotoCandidateSource source,
      Integer positionHint,
      int maxPerPlace,
      List<String> allowedPrefixes) {
    if (file == null) {
      return new Reject(RejectReason.NOT_FOUND);
    }
    if (file.mime() == null || !MIME.contains(file.mime())) {
      return new Reject(RejectReason.UNSUPPORTED_MEDIA);
    }
    Optional<CommonsLicense> license = CommonsLicense.of(file.license());
    if (license.isEmpty() || file.nonFree()) {
      return new Reject(RejectReason.LICENSE);
    }
    String author = Html.toText(file.artistHtml(), AUTHOR_MAX);
    if (author.isEmpty()) {
      return new Reject(RejectReason.NO_AUTHOR);
    }
    // Commons gắn tham số utm_* vào url và thumburl: bỏ trước khi kiểm host và trước khi lưu.
    String original = withoutQuery(file.url());
    String thumb = withoutQuery(file.thumbUrl());
    String display =
        file.width() > DISPLAY_WIDTH && thumb != null
            ? thumb.replace("/500px-", "/" + DISPLAY_WIDTH + "px-")
            : original;
    if (!allowed(file.descriptionUrl(), allowedPrefixes)
        || !allowed(original, allowedPrefixes)
        || !allowed(thumb, allowedPrefixes)) {
      return new Reject(RejectReason.HOST);
    }
    String page = comparable(file.descriptionUrl());
    if (existing.stream().anyMatch(p -> comparable(p.sourcePageUrl()).equals(page))) {
      return new Reject(RejectReason.DUPLICATE);
    }
    Set<Integer> taken = new HashSet<>();
    existing.forEach(p -> taken.add(p.position()));
    int position;
    if (source == PhotoCandidateSource.CURATED) {
      int hint = positionHint == null ? FIRST_CURATED_FALLBACK : positionHint;
      position = taken.contains(hint) ? firstFree(taken, FIRST_CURATED_FALLBACK) : hint;
    } else {
      long visible = existing.stream().filter(p -> !p.removed()).count();
      if (visible >= maxPerPlace) {
        return new Reject(RejectReason.LIMIT);
      }
      position = firstFree(taken, FIRST_AUTOMATIC);
    }
    return new Accept(
        new NewPhoto(
            position,
            file.descriptionUrl(),
            thumb,
            display,
            author,
            license.get().code(),
            license.get().url()));
  }

  private static String withoutQuery(String url) {
    if (url == null) {
      return null;
    }
    int cut = url.indexOf('?');
    int hash = url.indexOf('#');
    if (hash >= 0 && (cut < 0 || hash < cut)) {
      cut = hash;
    }
    return cut < 0 ? url : url.substring(0, cut);
  }

  private static boolean allowed(String url, List<String> prefixes) {
    return url != null && prefixes.stream().anyMatch(url::startsWith);
  }

  private static int firstFree(Set<Integer> taken, int from) {
    int position = from;
    while (taken.contains(position)) {
      position++;
    }
    return position;
  }

  /** So sánh URL trang file theo dạng đã giải mã, vì seed lưu dạng mã hoá phần trăm. */
  private static String comparable(String url) {
    if (url == null) {
      return "";
    }
    try {
      return URLDecoder.decode(url.replace("+", "%2B"), StandardCharsets.UTF_8).replace(' ', '_');
    } catch (IllegalArgumentException e) {
      return url;
    }
  }

  /** Chuyển {@code Artist} HTML thành text thuần (RULE-12). */
  final class Html {
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern ENTITY = Pattern.compile("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,6});");

    private Html() {}

    static String toText(String html, int max) {
      if (html == null) {
        return "";
      }
      String text = TAG.matcher(html).replaceAll(" ");
      Matcher m = ENTITY.matcher(text);
      StringBuilder out = new StringBuilder();
      while (m.find()) {
        m.appendReplacement(out, Matcher.quoteReplacement(entity(m.group(1), m.group())));
      }
      m.appendTail(out);
      String collapsed = out.toString().replaceAll("[\\s\\u00A0]+", " ").strip();
      if (collapsed.length() > max) {
        collapsed = collapsed.substring(0, max).strip();
      }
      return collapsed;
    }

    private static String entity(String body, String raw) {
      if (body.startsWith("#x") || body.startsWith("#X")) {
        return codePoint(Integer.parseInt(body.substring(2), 16), raw);
      }
      if (body.startsWith("#")) {
        return codePoint(Integer.parseInt(body.substring(1)), raw);
      }
      return switch (body) {
        case "amp" -> "&";
        case "lt" -> "<";
        case "gt" -> ">";
        case "quot" -> "\"";
        case "apos" -> "'";
        case "nbsp" -> " ";
        default -> raw;
      };
    }

    private static String codePoint(int cp, String raw) {
      return Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : raw;
    }
  }
}
