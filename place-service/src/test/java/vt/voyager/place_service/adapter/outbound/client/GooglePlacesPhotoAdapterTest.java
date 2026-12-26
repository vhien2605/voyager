package vt.voyager.place_service.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vt.voyager.place_service.adapter.FakeGooglePlaces;
import vt.voyager.place_service.domain.exception.ProviderPhotoUnavailableException;
import vt.voyager.place_service.domain.value.ProviderPhoto;

/** TC-024: request đúng hợp đồng Google, kết quả không mang tên ảnh, lỗi thành exception. */
class GooglePlacesPhotoAdapterTest {
  static final FakeGooglePlaces GOOGLE = new FakeGooglePlaces();

  final GooglePlacesPhotoAdapter adapter =
      new GooglePlacesPhotoAdapter(GOOGLE.baseUrl(), "test-key", Duration.ofSeconds(2));

  @BeforeEach
  void reset() {
    GOOGLE.reset();
  }

  @AfterAll
  static void stop() {
    GOOGLE.close();
  }

  @Test
  void fetchesDetailsThenAtMostThreeMediaUrls() {
    List<ProviderPhoto> photos = adapter.fetch("X", 3);

    assertThat(GOOGLE.requests.getFirst()).containsExactly("GET", "/v1/places/X", "test-key", "photos");
    assertThat(GOOGLE.requests.subList(1, GOOGLE.requests.size()))
        .extracting(r -> r.get(0) + " " + r.get(1) + " " + r.get(2))
        .containsExactlyInAnyOrder(
            "GET /v1/places/X/photos/P1/media?maxWidthPx=1280&skipHttpRedirect=true test-key",
            "GET /v1/places/X/photos/P2/media?maxWidthPx=1280&skipHttpRedirect=true test-key",
            "GET /v1/places/X/photos/P3/media?maxWidthPx=1280&skipHttpRedirect=true test-key");

    assertThat(photos)
        .containsExactly(
            photo(1), photo(2), photo(3));
    assertThat(photos.toString()).doesNotContain("places/X/photos");
  }

  @Test
  void forbiddenIsUnavailable() {
    GOOGLE.status = 403;
    assertThatThrownBy(() -> adapter.fetch("X", 3))
        .isInstanceOf(ProviderPhotoUnavailableException.class);
  }

  @Test
  void malformedBodyIsUnavailable() {
    GOOGLE.detailsBody = "không phải json";
    assertThatThrownBy(() -> adapter.fetch("X", 3))
        .isInstanceOf(ProviderPhotoUnavailableException.class);
    GOOGLE.detailsBody = "{\"photos\":[{\"widthPx\":1}]}";
    assertThatThrownBy(() -> adapter.fetch("X", 3))
        .isInstanceOf(ProviderPhotoUnavailableException.class);
  }

  @Test
  void slowGoogleIsUnavailableWithinTheDeadline() {
    GOOGLE.delayMillis = 3000;
    long start = System.nanoTime();
    assertThatThrownBy(() -> adapter.fetch("X", 3))
        .isInstanceOf(ProviderPhotoUnavailableException.class);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThanOrEqualTo(Duration.ofMillis(2500));
  }

  @Test
  void malformedPlaceIdIsRefusedWithoutARequest() {
    for (String id : new String[] {null, "", "X/../Y", "X?key=1"}) {
      assertThatThrownBy(() -> adapter.fetch(id, 3)).isInstanceOf(ProviderPhotoUnavailableException.class);
    }
    assertThat(GOOGLE.requests).isEmpty();
  }

  @Test
  void placeWithoutPhotosHasNone() {
    GOOGLE.detailsBody = "{}";
    assertThat(adapter.fetch("X", 3)).isEmpty();
  }

  @Test
  void maxLimitsTheMediaRequests() {
    assertThat(adapter.fetch("X", 1)).containsExactly(photo(1));
    assertThat(GOOGLE.requests).hasSize(2);
  }

  @Test
  void attributionWithoutUriIsKeptWithNullUri() {
    GOOGLE.detailsBody =
        "{\"photos\":[{\"name\":\"places/X/photos/P1\",\"widthPx\":10,\"heightPx\":5,"
            + "\"authorAttributions\":[{\"displayName\":\"Lê C\"}]}]}";

    assertThat(adapter.fetch("X", 3))
        .containsExactly(
            new ProviderPhoto(
                "https://lh3.example/P1", 10, 5, List.of(new ProviderPhoto.Attribution("Lê C", null))));
  }

  /** RULE-08: ảnh Google không có ghi công thì không được hiện; dữ liệu lạ thì coi như lỗi. */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"photos\":{}}",
        "{\"photos\":[{\"widthPx\":1}]}",
        "{\"photos\":[{\"name\":\"other/X\",\"authorAttributions\":[{\"displayName\":\"A\"}]}]}",
        "{\"photos\":[{\"name\":\"places/X/photos/P1\",\"authorAttributions\":[]}]}",
        "{\"photos\":[{\"name\":\"places/X/photos/P1\"}]}",
        "{\"photos\":[{\"name\":\"places/X/photos/P1\",\"authorAttributions\":[{\"displayName\":\" \"}]}]}"
      })
  void unexpectedDetailsAreUnavailable(String body) {
    GOOGLE.detailsBody = body;
    assertThatThrownBy(() -> adapter.fetch("X", 3))
        .isInstanceOf(ProviderPhotoUnavailableException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"photoUri\":\"javascript:alert(1)\"}", "rác"})
  void mediaWithoutAnHttpPhotoUriIsUnavailable(String body) {
    GOOGLE.mediaBody = body;
    assertThatThrownBy(() -> adapter.fetch("X", 3))
        .isInstanceOf(ProviderPhotoUnavailableException.class);
  }

  @Test
  void mediaErrorIsUnavailable() {
    GOOGLE.mediaStatus = 500;
    assertThatThrownBy(() -> adapter.fetch("X", 3))
        .isInstanceOf(ProviderPhotoUnavailableException.class);
  }

  @Test
  void unreachableGoogleIsUnavailable() {
    var closed =
        new GooglePlacesPhotoAdapter(java.net.URI.create("http://127.0.0.1:1"), "test-key", Duration.ofSeconds(2));
    assertThatThrownBy(() -> closed.fetch("X", 3))
        .isInstanceOf(ProviderPhotoUnavailableException.class);
  }

  private static ProviderPhoto photo(int n) {
    return new ProviderPhoto(
        "https://lh3.example/P" + n,
        4000 + n,
        3000 + n,
        List.of(new ProviderPhoto.Attribution("Trần B" + n, "https://maps.google.com/b" + n)));
  }
}
