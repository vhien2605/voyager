package vt.voyager.place_service.adapter.outbound.client;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.configuration.PhotoImportProperties;
import vt.voyager.place_service.domain.exception.PhotoUnavailableException;
import vt.voyager.place_service.domain.port.PhotoSourceFetcher;
import vt.voyager.place_service.domain.value.FetchedImage;

/**
 * Tải ảnh từ Commons hoặc Flickr. User-Agent theo ADR-005. Chỉ nhận JPEG, PNG, WebP tối đa 5 MB
 * (RULE-22); đọc tối đa 5 MB + 1 byte để phát hiện file quá cỡ mà không tải hết.
 */
@Component
public class HttpPhotoSourceFetcher implements PhotoSourceFetcher {
  static final int MAX_BYTES = 5 * 1024 * 1024;
  static final Set<String> ALLOWED = Set.of("image/jpeg", "image/png", "image/webp");
  static final Duration TIMEOUT = Duration.ofSeconds(10);

  private final HttpClient http =
      HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NORMAL).build();
  private final String userAgent;
  private final List<String> allowedPrefixes;

  public HttpPhotoSourceFetcher(PhotoImportProperties properties) {
    this.allowedPrefixes = properties.allowedUrlPrefixes();
    String contact = properties.contact();
    this.userAgent =
        "Voyager-PlaceImporter/1.0" + (contact == null || contact.isBlank() ? "" : " (" + contact + ")");
  }

  @Override
  public FetchedImage fetch(URI source) {
    String url = source.toString();
    if (!allowedPrefixes.isEmpty() && allowedPrefixes.stream().noneMatch(url::startsWith)) {
      throw new PhotoUnavailableException("Nguồn ảnh không được phép theo cấu hình");
    }
    var request =
        HttpRequest.newBuilder(source).timeout(TIMEOUT).header("User-Agent", userAgent).GET().build();
    try {
      HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
      try (InputStream body = response.body()) {
        if (response.statusCode() / 100 != 2) {
          throw new PhotoUnavailableException("Nguồn trả HTTP " + response.statusCode());
        }
        String type =
            response.headers().firstValue("Content-Type").orElse("").split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED.contains(type)) {
          throw new PhotoUnavailableException("Content-Type không phải ảnh cho phép: " + type);
        }
        byte[] bytes = body.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
          throw new PhotoUnavailableException("Ảnh lớn hơn 5 MB");
        }
        return new FetchedImage(type, bytes);
      }
    } catch (IOException e) {
      throw new PhotoUnavailableException("Không tải được ảnh: " + e.getClass().getSimpleName(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new PhotoUnavailableException("Bị ngắt khi tải ảnh", e);
    }
  }
}
