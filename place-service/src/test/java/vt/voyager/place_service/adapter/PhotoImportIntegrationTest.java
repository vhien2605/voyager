package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** TC-017, TC-018, TC-019 (a), TC-020: nhập ảnh CC vào bucket và các đường lỗi. */
class PhotoImportIntegrationTest extends PhotoTestSupport {

  static final UUID A = UUID.fromString("7e570000-0000-4000-8000-0000000000a1");
  static final UUID PHOTO = UUID.fromString("7e570000-0000-4000-8000-0000000000f1");
  static final byte[] THUMB = jpeg(100 * 1024, 1);
  static final byte[] DISPLAY = jpeg(100 * 1024, 2);

  final HttpClient anonymous = HttpClient.newHttpClient();

  @BeforeEach
  void placeA() {
    insertPlace(A, "Bảo tàng ảnh thử");
  }

  @Test
  void importStoresBothSizesAndServesThemWithAttribution() throws Exception {
    insertPhoto(A, PHOTO, 0, "/thumb.jpg", "/display.jpg");
    SOURCE.put("/thumb.jpg", FakeResponse.image(THUMB));
    SOURCE.put("/display.jpg", FakeResponse.image(DISPLAY));

    importer.runOnce(20);

    var row = photoRow(PHOTO);
    assertThat(row.get("status")).isEqualTo("STORED");
    assertThat(row.get("thumb_key")).isEqualTo("places/" + A + "/" + PHOTO + "-thumb");
    assertThat(row.get("display_key")).isEqualTo("places/" + A + "/" + PHOTO + "-display");

    String detail = get("/api/places/" + A);
    assertThat(JsonPath.<List<Object>>read(detail, "$.photos")).hasSize(1);
    assertThat((String) JsonPath.read(detail, "$.photos[0].author")).isEqualTo("Nguyễn A");
    assertThat((String) JsonPath.read(detail, "$.photos[0].license")).isEqualTo("CC-BY-SA-4.0");
    assertThat((String) JsonPath.read(detail, "$.photos[0].licenseUrl"))
        .isEqualTo("https://creativecommons.org/licenses/by-sa/4.0/");
    assertThat((String) JsonPath.read(detail, "$.photos[0].sourceUrl"))
        .isEqualTo("https://commons.wikimedia.org/wiki/File:Test-" + PHOTO + ".jpg");
    assertThat((String) JsonPath.read(detail, "$.photos[0].source")).isEqualTo("WIKIMEDIA_COMMONS");

    String list = get("/api/places?q=anh%20thu");
    String thumbnailUrl = JsonPath.read(list, "$.items[0].thumbnailUrl");
    assertThat(thumbnailUrl).isNotNull();
    assertThat(download(thumbnailUrl).body()).isEqualTo(THUMB);

    var display = download(JsonPath.read(detail, "$.photos[0].displayUrl"));
    assertThat(display.statusCode()).isEqualTo(200);
    assertThat(display.body()).isEqualTo(DISPLAY);

    assertThat(requestedPaths()).containsExactlyInAnyOrder("/thumb.jpg", "/display.jpg");
    assertThat(SOURCE_REQUESTS).allSatisfy(r -> assertThat(r[1]).startsWith("Voyager-PlaceImporter/"));
  }

  static Stream<Arguments> badSources() {
    return Stream.of(
        Arguments.of("html", new FakeResponse(200, "text/html", "<html></html>".getBytes(), 0)),
        Arguments.of("6 MB", FakeResponse.image(jpeg(6 * 1024 * 1024, 3))),
        Arguments.of("404", new FakeResponse(404, "text/plain", new byte[0], 0)),
        Arguments.of("500", new FakeResponse(500, "text/plain", new byte[0], 0)));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("badSources")
  void aBadSourceFailsThePhotoAndHidesIt(String name, FakeResponse thumb) {
    insertPhoto(A, PHOTO, 0, "/thumb.jpg", "/display.jpg");
    SOURCE.put("/thumb.jpg", thumb);
    SOURCE.put("/display.jpg", FakeResponse.image(DISPLAY));

    importer.runOnce(20);

    var row = photoRow(PHOTO);
    assertThat(row.get("status")).isEqualTo("FAILED");
    assertThat(row.get("attempts")).isEqualTo(1);
    assertThat((String) row.get("last_error")).isNotBlank();
    assertThat(JsonPath.<List<Object>>read(get("/api/places/" + A), "$.photos")).isEmpty();
  }

  @Test
  void afterFiveFailuresTheSourceIsNotAskedAgain() {
    insertPhoto(A, PHOTO, 0, "/thumb.jpg", "/display.jpg");
    SOURCE.put("/thumb.jpg", new FakeResponse(500, "text/plain", new byte[0], 0));

    for (int round = 1; round <= 5; round++) {
      importer.runOnce(20);
      assertThat(photoRow(PHOTO).get("attempts")).isEqualTo(round);
    }
    int asked = SOURCE_REQUESTS.size();
    importer.runOnce(20);

    assertThat(SOURCE_REQUESTS).hasSize(asked);
    assertThat(photoRow(PHOTO).get("attempts")).isEqualTo(5);
  }

  @Test
  void storageDownFailsThePhotoButTheDetailStillLoads() {
    insertPhoto(A, PHOTO, 0, "/thumb.jpg", "/display.jpg");
    SOURCE.put("/thumb.jpg", FakeResponse.image(THUMB));
    SOURCE.put("/display.jpg", FakeResponse.image(DISPLAY));
    var docker = STORAGE.getDockerClient();
    docker.pauseContainerCmd(STORAGE.getContainerId()).exec();
    try {
      importer.runOnce(20);
    } finally {
      docker.unpauseContainerCmd(STORAGE.getContainerId()).exec();
    }

    assertThat(photoRow(PHOTO).get("status")).isEqualTo("FAILED");
    assertThat(JsonPath.<List<Object>>read(get("/api/places/" + A), "$.photos")).isEmpty();
  }

  @Test
  void removedPhotoDisappearsAtOnceAndItsObjectsAreDeleted() {
    insertPhoto(A, PHOTO, 0, "/thumb.jpg", "/display.jpg");
    SOURCE.put("/thumb.jpg", FakeResponse.image(THUMB));
    SOURCE.put("/display.jpg", FakeResponse.image(DISPLAY));
    importer.runOnce(20);
    var keys = photoRow(PHOTO);

    jdbc.update("update place_photos set status = 'REMOVED' where id = ?", PHOTO);
    assertThat(JsonPath.<List<Object>>read(get("/api/places/" + A), "$.photos")).isEmpty();

    importer.runOnce(20);

    for (String key : List.of((String) keys.get("thumb_key"), (String) keys.get("display_key"))) {
      assertThatThrownBy(() -> s3.headObject(b -> b.bucket(BUCKET).key(key)))
          .as(key)
          .isInstanceOf(NoSuchKeyException.class);
    }
    var row = photoRow(PHOTO);
    assertThat(row.get("status")).isEqualTo("REMOVED");
    assertThat(row.get("thumb_key")).isNull();
    assertThat(row.get("display_key")).isNull();
  }

  @Test
  void twoConcurrentRunsFetchEachSourceExactlyOnce() {
    List<UUID> photos = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      UUID photo = UUID.randomUUID();
      photos.add(photo);
      insertPhoto(A, photo, i, "/t" + i + ".jpg", "/d" + i + ".jpg");
      SOURCE.put("/t" + i + ".jpg", new FakeResponse(200, "image/jpeg", jpeg(1024, i), 200));
      SOURCE.put("/d" + i + ".jpg", new FakeResponse(200, "image/jpeg", jpeg(2048, i), 200));
    }

    CompletableFuture.allOf(
            CompletableFuture.runAsync(() -> importer.runOnce(20)),
            CompletableFuture.runAsync(() -> importer.runOnce(20)))
        .join();

    for (UUID photo : photos) {
      assertThat(photoRow(photo).get("status")).as(photo.toString()).isEqualTo("STORED");
    }
    Map<String, Long> perPath =
        requestedPaths().stream().collect(Collectors.groupingBy(p -> p, Collectors.counting()));
    assertThat(perPath).hasSize(20).allSatisfy((path, count) -> assertThat(count).as(path).isEqualTo(1));
  }

  private HttpResponse<byte[]> download(String url) {
    try {
      return anonymous.send(
          HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
