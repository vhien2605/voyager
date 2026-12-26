package vt.voyager.place_service.adapter.outbound.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.domain.exception.ProviderPhotoUnavailableException;
import vt.voyager.place_service.domain.port.ProviderPhotoSource;
import vt.voyager.place_service.domain.value.ProviderPhoto;

/**
 * Google Places API (New), chỉ đọc ảnh (ADR-006): {@code GET /v1/places/{id}} với field mask
 * {@code photos}, rồi {@code GET /v1/{photo}/media?skipHttpRedirect=true} song song. Mọi lời gọi
 * chung một hạn chót. Kết quả không giữ tên ảnh hay mã Place của Google (RULE-08).
 */
public class GooglePlacesPhotoAdapter implements ProviderPhotoSource {
  static final int MAX_WIDTH_PX = 1280;
  private static final Pattern PLACE_ID = Pattern.compile("[A-Za-z0-9_-]{1,300}");
  private static final Pattern PHOTO_NAME =
      Pattern.compile("places/[A-Za-z0-9_-]{1,300}/photos/[A-Za-z0-9_-]{1,1000}");

  private final String baseUrl;
  private final String apiKey;
  private final Duration deadline;
  private final HttpClient http;
  private final JsonMapper json = JsonMapper.builder().build();

  public GooglePlacesPhotoAdapter(URI baseUrl, String apiKey, Duration deadline) {
    this.baseUrl = baseUrl.toString().replaceAll("/+$", "");
    this.apiKey = apiKey;
    this.deadline = deadline;
    this.http = HttpClient.newBuilder().connectTimeout(deadline).build();
  }

  @Override
  public List<ProviderPhoto> fetch(String externalId, int max) {
    if (externalId == null || !PLACE_ID.matcher(externalId).matches()) {
      throw new ProviderPhotoUnavailableException("Mã Place của Google không hợp lệ");
    }
    Instant until = Instant.now().plus(deadline);
    JsonNode details = await(send("/v1/places/" + externalId, true, until), until);
    JsonNode photos = details.path("photos");
    if (photos.isMissingNode()) {
      return List.of();
    }
    if (!photos.isArray()) {
      throw new ProviderPhotoUnavailableException("Google trả photos không phải mảng");
    }
    var chosen = new ArrayList<JsonNode>();
    var media = new ArrayList<CompletableFuture<JsonNode>>();
    for (JsonNode photo : photos) {
      if (chosen.size() == max) {
        break;
      }
      String name = photo.path("name").asString("");
      if (!PHOTO_NAME.matcher(name).matches()) {
        throw new ProviderPhotoUnavailableException("Google trả tên ảnh không hợp lệ");
      }
      chosen.add(photo);
      media.add(send("/v1/" + name + "/media?maxWidthPx=" + MAX_WIDTH_PX + "&skipHttpRedirect=true", false, until));
    }
    var result = new ArrayList<ProviderPhoto>();
    for (int i = 0; i < chosen.size(); i++) {
      String photoUri = await(media.get(i), until).path("photoUri").asString("");
      if (!photoUri.startsWith("https://") && !photoUri.startsWith("http://")) {
        throw new ProviderPhotoUnavailableException("Google không trả photoUri");
      }
      JsonNode photo = chosen.get(i);
      result.add(
          new ProviderPhoto(
              photoUri,
              photo.path("widthPx").asInt(0),
              photo.path("heightPx").asInt(0),
              attributions(photo.path("authorAttributions"))));
    }
    return result;
  }

  private static List<ProviderPhoto.Attribution> attributions(JsonNode list) {
    var result = new ArrayList<ProviderPhoto.Attribution>();
    for (JsonNode a : list) {
      String name = a.path("displayName").asString("");
      if (name.isBlank()) {
        // Ảnh không có ghi công thì không được hiện (RULE-08).
        throw new ProviderPhotoUnavailableException("Ảnh Google thiếu authorAttributions");
      }
      String uri = a.path("uri").asString(null);
      result.add(new ProviderPhoto.Attribution(name, uri == null || uri.isBlank() ? null : uri));
    }
    if (result.isEmpty()) {
      throw new ProviderPhotoUnavailableException("Ảnh Google thiếu authorAttributions");
    }
    return result;
  }

  private CompletableFuture<JsonNode> send(String path, boolean details, Instant until) {
    Duration left = Duration.between(Instant.now(), until);
    if (left.isNegative() || left.isZero()) {
      throw new ProviderPhotoUnavailableException("Google quá hạn");
    }
    var request =
        HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(left).header("X-Goog-Api-Key", apiKey).GET();
    if (details) {
      request.header("X-Goog-FieldMask", "photos");
    }
    return http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString())
        .thenApply(
            response -> {
              if (response.statusCode() != 200) {
                throw new ProviderPhotoUnavailableException("Google trả HTTP " + response.statusCode());
              }
              try {
                return json.readTree(response.body());
              } catch (JacksonException e) {
                throw new ProviderPhotoUnavailableException("Google trả body không đọc được");
              }
            });
  }

  private static JsonNode await(CompletableFuture<JsonNode> call, Instant until) {
    try {
      long left = Math.max(1, Duration.between(Instant.now(), until).toMillis());
      return call.get(left, TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      call.cancel(true);
      throw new ProviderPhotoUnavailableException("Google quá hạn");
    } catch (ExecutionException e) {
      if (e.getCause() instanceof ProviderPhotoUnavailableException unavailable) {
        throw unavailable;
      }
      throw new ProviderPhotoUnavailableException("Không gọi được Google: " + e.getCause().getClass().getSimpleName());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ProviderPhotoUnavailableException("Bị ngắt khi gọi Google");
    }
  }
}
