package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * TC-026: danh sách và chi tiết không gọi Google, không tải ảnh và không cần storage (storage trỏ
 * vào cổng đóng). TC-027: từ khoá tìm kiếm không vào log.
 */
@ExtendWith(OutputCaptureExtension.class)
class ExternalIndependenceIntegrationTest extends ApiTestSupport {
  static final FakeGooglePlaces GOOGLE = new FakeGooglePlaces();
  static final FakeGooglePlaces PHOTO_SOURCE = new FakeGooglePlaces();
  static final UUID CAFE = UUID.fromString("7e570000-0000-4000-8000-0000000000f1");

  @DynamicPropertySource
  static void externals(DynamicPropertyRegistry registry) {
    registry.add("voyager.google.api-key", () -> "test-key");
    registry.add("voyager.google.base-url", () -> GOOGLE.baseUrl().toString());
    registry.add("voyager.storage.endpoint", () -> "http://127.0.0.1:1");
    registry.add("voyager.storage.public-url", () -> "http://127.0.0.1:1");
  }

  @AfterAll
  static void stop() {
    GOOGLE.close();
    PHOTO_SOURCE.close();
  }

  @BeforeEach
  void eligibleCafe() {
    jdbc.update(
        "insert into places(id, name, description, area, address, data_updated_on)"
            + " values (?, 'Quán độc lập', 'Mô tả', 'DA_NANG', 'Địa chỉ', date '2026-12-25')",
        CAFE);
    jdbc.update("insert into place_category_links(place_id, category) values (?, 'CAFE')", CAFE);
    jdbc.update(
        "insert into place_provider_refs(place_id, provider, external_id) values (?, 'GOOGLE', 'X')",
        CAFE);
    String source = PHOTO_SOURCE.baseUrl() + "/photo.jpg";
    jdbc.update(
        "insert into place_photos(id, place_id, position, source, source_page_url, thumb_source_url,"
            + " display_source_url, author, license, license_url)"
            + " values (?, ?, 0, 'WIKIMEDIA_COMMONS', 'https://commons/x', ?, ?, 'A', 'CC-BY-4.0',"
            + " 'https://creativecommons.org/licenses/by/4.0/')",
        UUID.randomUUID(),
        CAFE,
        source,
        source);
    GOOGLE.reset();
    PHOTO_SOURCE.reset();
  }

  @AfterEach
  void removeCafe() {
    jdbc.update("delete from place_photos where place_id = ?", CAFE);
    jdbc.update("delete from place_provider_refs where place_id = ?", CAFE);
    jdbc.update("delete from place_category_links where place_id = ?", CAFE);
    jdbc.update("delete from places where id = ?", CAFE);
  }

  @Test
  void listAndDetailNeverCallOutside() {
    Map<String, Object> quotaBefore = quota();
    List<String> lists =
        List.of(
            "/api/places",
            "/api/places?q=quan",
            "/api/places?q=hoi%20an",
            "/api/places?category=CAFE",
            "/api/places?category=CAFE&category=HOTEL",
            "/api/places?area=DA_NANG",
            "/api/places?openNow=true",
            "/api/places?page=1&size=5",
            "/api/places?q=bien&area=DA_NANG&category=BEACH",
            "/api/places?size=50");
    for (String path : lists) {
      assertThat(get(path).statusCode()).as(path).isEqualTo(200);
    }
    List<String> details =
        List.of(
            "/api/places/" + CAFE,
            "/api/places/3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001",
            "/api/places/3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101",
            "/api/places/3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0117",
            "/api/places/3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0016");
    for (String path : details) {
      assertThat(get(path).statusCode()).as(path).isEqualTo(200);
    }

    assertThat((Boolean) JsonPath.read(get("/api/places/" + CAFE).body(), "$.providerPhotosAvailable"))
        .isTrue();
    assertThat(GOOGLE.requests).isEmpty();
    assertThat(PHOTO_SOURCE.requests).isEmpty();
    assertThat(quota()).isEqualTo(quotaBefore);
  }

  @Test
  void searchKeywordNeverReachesTheLog(CapturedOutput output) {
    assertThat(get("/api/places?q=bimat-zq81").statusCode()).isEqualTo(200);
    String tooLong = "bimat-zq81" + "x".repeat(91);
    assertThat(get("/api/places?q=" + tooLong).statusCode()).isEqualTo(400);

    assertThat(output.getAll()).doesNotContain("bimat-zq81");
  }

  private Map<String, Object> quota() {
    return jdbc.queryForMap(
        "select count(*) as months, coalesce(sum(calls), 0) as calls from provider_photo_quota");
  }
}
