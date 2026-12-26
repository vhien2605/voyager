package vt.voyager.place_service.adapter.outbound.client;

import java.io.IOException;
import java.net.URI;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.domain.exception.GoogleRateLimitedException;
import vt.voyager.place_service.domain.exception.GoogleUnavailableException;
import vt.voyager.place_service.domain.port.GooglePlaceSearch;
import vt.voyager.place_service.domain.value.SearchArea;

/**
 * Text Search (New) với field mask {@code places.id} (SKU IDs Only, ADR-022). Chỉ đọc {@code
 * places[].id}; trường khác bị bỏ qua (EC-006). Mã không đúng dạng thì coi như lỗi.
 */
public class GooglePlacesTextSearch implements GooglePlaceSearch {
  private static final Pattern PLACE_ID = Pattern.compile("[A-Za-z0-9_-]{1,300}");

  private final String baseUrl;
  private final String apiKey;
  private final Duration timeout;
  private final HttpClient http;
  private final JsonMapper json = JsonMapper.builder().build();

  public GooglePlacesTextSearch(URI baseUrl, String apiKey, Duration timeout) {
    this.baseUrl = baseUrl.toString().replaceAll("/+$", "");
    this.apiKey = apiKey;
    this.timeout = timeout;
    this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
  }

  @Override
  public List<String> searchIds(String textQuery, SearchArea area, int pageSize) {
    HttpResponse<String> response = send(body(textQuery, area, pageSize));
    int status = response.statusCode();
    if (status == 429 || status == 503) {
      throw rateLimited(status, response.headers().firstValue("Retry-After").orElse(null));
    }
    if (status != 200) {
      throw new GoogleUnavailableException("Google trả HTTP " + status);
    }
    return parse(response.body());
  }

  private String body(String textQuery, SearchArea area, int pageSize) {
    Map<String, Object> rectangle = new LinkedHashMap<>();
    rectangle.put("low", Map.of("latitude", area.lowLatitude(), "longitude", area.lowLongitude()));
    rectangle.put("high", Map.of("latitude", area.highLatitude(), "longitude", area.highLongitude()));
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("textQuery", textQuery);
    body.put("pageSize", pageSize);
    body.put("languageCode", "vi");
    body.put("locationRestriction", Map.of("rectangle", rectangle));
    return json.writeValueAsString(body);
  }

  private HttpResponse<String> send(String body) {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(baseUrl + "/v1/places:searchText"))
            .timeout(timeout)
            .header("Content-Type", "application/json")
            .header("X-Goog-Api-Key", apiKey)
            .header("X-Goog-FieldMask", "places.id")
            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
            .build();
    try {
      return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new GoogleUnavailableException("Google không phản hồi: " + e.getClass().getSimpleName(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new GoogleUnavailableException("Bị ngắt khi gọi Google", e);
    }
  }

  static GoogleRateLimitedException rateLimited(int status, String retryAfter) {
    if (retryAfter != null) {
      String value = retryAfter.strip();
      if (value.matches("[0-9]{1,9}")) {
        return new GoogleRateLimitedException(status, Duration.ofSeconds(Long.parseLong(value)), null);
      }
      try {
        Instant at = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        return new GoogleRateLimitedException(status, null, at);
      } catch (DateTimeParseException ignored) {
        // giá trị lạ: dùng mặc định
      }
    }
    return new GoogleRateLimitedException(status, null, null);
  }

  private List<String> parse(String body) {
    JsonNode places;
    try {
      places = json.readTree(body).path("places");
    } catch (JacksonException e) {
      throw new GoogleUnavailableException("Google trả body không đọc được");
    }
    List<String> ids = new ArrayList<>();
    if (places.isArray()) {
      for (JsonNode place : places) {
        String id = place.path("id").asString("");
        if (!PLACE_ID.matcher(id).matches()) {
          throw new GoogleUnavailableException("Google trả mã Place không hợp lệ");
        }
        ids.add(id);
      }
    }
    return ids;
  }
}
