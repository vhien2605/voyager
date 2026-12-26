package vt.voyager.place_service.adapter.outbound.client;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.domain.exception.CommonsRateLimitedException;
import vt.voyager.place_service.domain.exception.CommonsUnavailableException;
import vt.voyager.place_service.domain.port.CommonsCategoryClient;
import vt.voyager.place_service.domain.port.CommonsClient;
import vt.voyager.place_service.domain.value.CommonsCategoryName;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.CommonsFileName;

/**
 * Gọi MediaWiki Action API của Commons cho cả lô ({@code prop=imageinfo}, ADR-019), kèm User-Agent
 * theo chính sách Wikimedia. Tiêu đề được Commons chuẩn hoá hoặc chuyển hướng thì kết quả vẫn gắn
 * về tên đã hỏi. Metadata trả về chưa được tin: {@code PhotoDecision} kiểm sau. Liệt kê file của
 * category bằng {@code list=categorymembers} (ADR-024).
 */
public class MediaWikiCommonsClient implements CommonsClient, CommonsCategoryClient {
  private final URI endpoint;
  private final String userAgent;
  private final Duration timeout;
  private final HttpClient http;
  private final JsonMapper json = JsonMapper.builder().build();

  public MediaWikiCommonsClient(URI endpoint, String userAgent, Duration timeout) {
    this.endpoint = endpoint;
    this.userAgent = userAgent;
    this.timeout = timeout;
    this.http =
        HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NORMAL).build();
  }

  @Override
  public Map<CommonsFileName, CommonsFile> fetch(Set<CommonsFileName> files) {
    if (files.isEmpty()) {
      return Map.of();
    }
    String titles = files.stream().map(CommonsFileName::pageTitle).collect(Collectors.joining("|"));
    String body =
        send(
            "prop=imageinfo&iiprop="
                + URLEncoder.encode("url|extmetadata|mime|size", StandardCharsets.UTF_8)
                + "&iiextmetadatafilter="
                + URLEncoder.encode("License|Artist|NonFree", StandardCharsets.UTF_8)
                + "&iiurlwidth=500&titles="
                + URLEncoder.encode(titles, StandardCharsets.UTF_8));
    return parse(body, files);
  }

  /**
   * File mới trước, tối đa {@code limit}; chỉ giữ tên file ảnh hợp lệ. Rỗng khi trang category
   * không tồn tại và không có file nào.
   */
  @Override
  public Optional<List<CommonsFileName>> categoryFiles(CommonsCategoryName category, int limit) {
    String title = URLEncoder.encode(category.pageTitle(), StandardCharsets.UTF_8);
    String body =
        send(
            "list=categorymembers&cmtitle="
                + title
                + "&cmtype=file&cmlimit="
                + limit
                + "&cmsort=timestamp&cmdir=desc&titles="
                + title);
    JsonNode query = read(body).path("query");
    List<CommonsFileName> files = new ArrayList<>();
    for (JsonNode member : query.path("categorymembers")) {
      CommonsFileName.parse(member.path("title").asString("")).ifPresent(files::add);
    }
    JsonNode members = query.path("categorymembers");
    boolean missing = query.path("pages").path(0).path("missing").asBoolean(false);
    if (missing && (!members.isArray() || members.isEmpty())) {
      return Optional.empty();
    }
    return Optional.of(List.copyOf(files));
  }

  /** Gửi một truy vấn; 429/503 thành RateLimited, HTTP khác 200 thành Unavailable. */
  private String send(String params) {
    URI uri = URI.create(endpoint + "?action=query&format=json&formatversion=2&" + params);
    HttpRequest request =
        HttpRequest.newBuilder(uri)
            .timeout(timeout)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .GET()
            .build();
    HttpResponse<String> response;
    try {
      response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new CommonsUnavailableException("Commons không phản hồi: " + e.getClass().getSimpleName(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new CommonsUnavailableException("Bị ngắt khi gọi Commons", e);
    }
    int status = response.statusCode();
    if (status == 429 || status == 503) {
      throw rateLimited(status, response.headers().firstValue("Retry-After").orElse(null));
    }
    if (status != 200) {
      throw new CommonsUnavailableException("Commons trả HTTP " + status);
    }
    return response.body();
  }

  private JsonNode read(String body) {
    JsonNode root;
    try {
      root = json.readTree(body);
    } catch (JacksonException e) {
      throw new CommonsUnavailableException("Commons trả body không đọc được");
    }
    if (root.has("error")) {
      throw new CommonsUnavailableException(
          "Commons trả lỗi " + root.path("error").path("code").asString("unknown"));
    }
    return root;
  }

  /** {@code Retry-After} là số giây hoặc ngày giờ HTTP; không đọc được thì để mặc định. */
  static CommonsRateLimitedException rateLimited(int status, String retryAfter) {
    if (retryAfter != null) {
      String value = retryAfter.strip();
      if (value.matches("[0-9]{1,9}")) {
        return new CommonsRateLimitedException(status, Duration.ofSeconds(Long.parseLong(value)), null);
      }
      try {
        Instant at = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        return new CommonsRateLimitedException(status, null, at);
      } catch (DateTimeParseException ignored) {
        // giá trị lạ: dùng mặc định
      }
    }
    return new CommonsRateLimitedException(status, null, null);
  }

  private Map<CommonsFileName, CommonsFile> parse(String body, Set<CommonsFileName> requested) {
    JsonNode root = read(body);
    JsonNode query = root.path("query");
    JsonNode pages = query.path("pages");
    if (!pages.isArray()) {
      throw new CommonsUnavailableException("Commons trả kết quả không có pages");
    }
    Map<String, String> normalized = renames(query.path("normalized"));
    Map<String, String> redirects = renames(query.path("redirects"));
    Map<String, CommonsFile> byTitle = new HashMap<>();
    for (JsonNode page : pages) {
      JsonNode info = page.path("imageinfo").path(0);
      if (page.path("missing").asBoolean(false) || !info.isObject()) {
        continue;
      }
      String title = page.path("title").asString("");
      JsonNode meta = info.path("extmetadata");
      byTitle.put(
          title,
          new CommonsFile(
              title.startsWith("File:") ? title.substring(5) : title,
              info.path("descriptionurl").asString(null),
              info.path("url").asString(null),
              info.path("thumburl").asString(null),
              info.path("width").asInt(0),
              info.path("mime").asString(null),
              meta.path("License").path("value").asString(null),
              "true".equalsIgnoreCase(meta.path("NonFree").path("value").asString("false")),
              meta.path("Artist").path("value").asString(null)));
    }
    Map<CommonsFileName, CommonsFile> found = new HashMap<>();
    for (CommonsFileName name : requested) {
      String title = name.pageTitle();
      title = normalized.getOrDefault(title, title);
      title = redirects.getOrDefault(title, title);
      CommonsFile file = byTitle.get(title);
      if (file != null) {
        found.put(name, file);
      }
    }
    return found;
  }

  private static Map<String, String> renames(JsonNode list) {
    Map<String, String> map = new HashMap<>();
    if (list.isArray()) {
      for (JsonNode entry : list) {
        map.put(entry.path("from").asString(""), entry.path("to").asString(""));
      }
    }
    return map;
  }
}
