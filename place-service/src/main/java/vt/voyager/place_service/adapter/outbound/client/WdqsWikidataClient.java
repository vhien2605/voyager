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
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.domain.exception.WikidataRateLimitedException;
import vt.voyager.place_service.domain.exception.WikidataUnavailableException;
import vt.voyager.place_service.domain.port.WikidataClient;
import vt.voyager.place_service.domain.value.CommonsCategoryName;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.WikidataEntity;

/**
 * Gọi Wikidata Query Service bằng một truy vấn SPARQL {@code VALUES} cho cả lô (ADR-016), kèm
 * User-Agent {@code Voyager/<version> (place-ingest; +<contact>)} mà WDQS bắt buộc. Mã Q lấy từ
 * thẻ OSM nên không tin cậy: chỉ mã đúng dạng {@code Q<số>} được đưa vào truy vấn.
 */
public class WdqsWikidataClient implements WikidataClient {
  private static final Pattern QID = Pattern.compile("Q[1-9][0-9]{0,11}");
  private static final String ENTITY = "http://www.wikidata.org/entity/";

  private final URI endpoint;
  private final String userAgent;
  private final Duration timeout;
  private final HttpClient http;
  private final JsonMapper json = JsonMapper.builder().build();

  public WdqsWikidataClient(URI endpoint, String userAgent, Duration timeout) {
    this.endpoint = endpoint;
    this.userAgent = userAgent;
    this.timeout = timeout;
    this.http =
        HttpClient.newBuilder()
            .connectTimeout(timeout)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
  }

  @Override
  public Map<String, WikidataEntity> fetch(Set<String> qids) {
    String values =
        qids.stream()
            .filter(q -> q != null && QID.matcher(q).matches())
            .map(q -> "wd:" + q)
            .collect(Collectors.joining(" "));
    if (values.isEmpty()) {
      return Map.of();
    }
    HttpResponse<String> response = send(query(values));
    int status = response.statusCode();
    if (status == 429 || status == 503) {
      String retryAfter = response.headers().firstValue("Retry-After").orElse(null);
      throw rateLimited(status, retryAfter);
    }
    if (status != 200) {
      throw new WikidataUnavailableException("WDQS trả HTTP " + status);
    }
    return parse(response.body());
  }

  private static String query(String values) {
    return """
        SELECT ?item ?labelVi ?descVi ?image ?cat WHERE {
          VALUES ?item { %s }
          OPTIONAL { ?item rdfs:label ?labelVi FILTER(LANG(?labelVi) = "vi") }
          OPTIONAL { ?item schema:description ?descVi FILTER(LANG(?descVi) = "vi") }
          OPTIONAL { ?item wdt:P18 ?image }
          OPTIONAL { ?item wdt:P373 ?cat }
        }"""
        .formatted(values);
  }

  private HttpResponse<String> send(String sparql) {
    URI uri =
        URI.create(
            endpoint
                + "?format=json&query="
                + URLEncoder.encode(sparql, StandardCharsets.UTF_8));
    HttpRequest request =
        HttpRequest.newBuilder(uri)
            .timeout(timeout)
            .header("User-Agent", userAgent)
            .header("Accept", "application/sparql-results+json")
            .GET()
            .build();
    try {
      return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new WikidataUnavailableException("WDQS không phản hồi: " + e.getClass().getSimpleName(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new WikidataUnavailableException("Bị ngắt khi gọi WDQS", e);
    }
  }

  /** {@code Retry-After} là số giây hoặc ngày giờ HTTP; không đọc được thì để mặc định (EC-012). */
  private WikidataRateLimitedException rateLimited(int status, String retryAfter) {
    if (retryAfter != null) {
      String value = retryAfter.strip();
      if (value.matches("[0-9]{1,9}")) {
        return new WikidataRateLimitedException(status, Duration.ofSeconds(Long.parseLong(value)), null);
      }
      try {
        Instant at = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        return new WikidataRateLimitedException(status, null, at);
      } catch (DateTimeParseException ignored) {
        // giá trị lạ: dùng mặc định
      }
    }
    return new WikidataRateLimitedException(status, null, null);
  }

  private Map<String, WikidataEntity> parse(String body) {
    JsonNode bindings;
    try {
      bindings = json.readTree(body).path("results").path("bindings");
    } catch (JacksonException e) {
      throw new WikidataUnavailableException("WDQS trả body không đọc được");
    }
    if (!bindings.isArray()) {
      throw new WikidataUnavailableException("WDQS trả kết quả không có bindings");
    }
    Map<String, WikidataEntity> found = new HashMap<>();
    for (JsonNode row : bindings) {
      String item = row.path("item").path("value").asString("");
      if (!item.startsWith(ENTITY)) {
        continue;
      }
      String qid = item.substring(ENTITY.length());
      WikidataEntity entity =
          new WikidataEntity(
              row.path("labelVi").path("value").asString(null),
              row.path("descVi").path("value").asString(null),
              CommonsFileName.fromWikidataUrl(row.path("image").path("value").asString(null)).stream().toList(),
              CommonsCategoryName.parse(row.path("cat").path("value").asString(null)).orElse(null));
      if (!entity.isEmpty()) {
        found.merge(qid, entity, WdqsWikidataClient::prefer);
      }
    }
    return Map.copyOf(found);
  }

  /**
   * Một mục có thể có nhiều nhãn {@code vi} (vi-VN…) và nhiều P18, mỗi tổ hợp là một dòng: giữ nhãn
   * và mô tả đầu, gộp mọi ảnh theo thứ tự gặp, giữ category P373 đầu tiên.
   */
  private static WikidataEntity prefer(WikidataEntity first, WikidataEntity other) {
    var images = new java.util.ArrayList<>(first.imageFiles());
    images.addAll(other.imageFiles());
    return new WikidataEntity(
        first.labelVi() != null ? first.labelVi() : other.labelVi(),
        first.descriptionVi() != null ? first.descriptionVi() : other.descriptionVi(),
        images,
        first.commonsCategory() != null ? first.commonsCategory() : other.commonsCategory());
  }
}
