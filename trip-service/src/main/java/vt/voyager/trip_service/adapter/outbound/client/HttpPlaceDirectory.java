package vt.voyager.trip_service.adapter.outbound.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Clock;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.trip_service.adapter.outbound.persistence.converter.OpeningHoursJson;
import vt.voyager.trip_service.domain.exception.DependencyUnavailableException;
import vt.voyager.trip_service.domain.port.PlaceDirectory;
import vt.voyager.trip_service.domain.value.Photo;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;

/**
 * {@code GET /api/places/{id}} của place-service (ADR-029). 404 là không có Place; mã lỗi khác,
 * timeout hoặc body hỏng là 503.
 */
public class HttpPlaceDirectory implements PlaceDirectory {
  @JsonIgnoreProperties(ignoreUnknown = true)
  record PlaceDetail(
      UUID id,
      String name,
      List<String> categories,
      Double latitude,
      Double longitude,
      OpeningHoursJson openingHours,
      Integer suggestedDurationMinutes,
      List<Photo> photos) {}

  private final RestClient http;
  private final String baseUrl;
  private final Clock clock;

  public HttpPlaceDirectory(RestClient http, String baseUrl, Clock clock) {
    this.http = http;
    this.baseUrl = baseUrl;
    this.clock = clock;
  }

  @Override
  public Optional<PlaceSnapshot> find(UUID placeId) {
    try {
      return http.get()
          .uri(baseUrl + "/api/places/{id}", placeId)
          .exchange(
              (request, response) -> {
                int status = response.getStatusCode().value();
                if (status == 404) {
                  return Optional.<PlaceSnapshot>empty();
                }
                if (status != 200) {
                  throw new IllegalStateException("place-service trả " + status);
                }
                return Optional.of(snapshot(placeId, response.bodyTo(PlaceDetail.class)));
              });
    } catch (RestClientException | IllegalStateException | DateTimeParseException e) {
      throw new DependencyUnavailableException("place-service", e);
    }
  }

  private PlaceSnapshot snapshot(UUID placeId, PlaceDetail body) {
    if (body == null || body.name() == null) {
      throw new IllegalStateException("Place rỗng");
    }
    return new PlaceSnapshot(
        placeId,
        body.name(),
        body.categories(),
        body.latitude(),
        body.longitude(),
        body.openingHours() == null ? null : body.openingHours().toDomain(),
        body.suggestedDurationMinutes(),
        body.photos() == null || body.photos().isEmpty() ? null : body.photos().getFirst(),
        false,
        clock.instant());
  }
}
