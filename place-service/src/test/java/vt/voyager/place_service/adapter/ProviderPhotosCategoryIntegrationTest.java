package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vt.voyager.place_service.adapter.inbound.facade.IngestFacade;

/**
 * TC-012 (place-coverage): với cấu hình mặc định mọi danh mục được lấy ảnh Google; ảnh CC vẫn được
 * ưu tiên. Ca {@code photo-categories=HOTEL} ở {@link ProviderPhotosHotelOnlyIntegrationTest}.
 */
class ProviderPhotosCategoryIntegrationTest extends EmptyCatalogTestSupport {
  static final FakeGooglePlaces GOOGLE = new FakeGooglePlaces();
  static final UUID VILLAGE = UUID.fromString("7e570000-0000-4000-8000-0000000000e7");

  @Autowired IngestFacade facade;

  @DynamicPropertySource
  static void google(DynamicPropertyRegistry registry) {
    registry.add("voyager.google.api-key", () -> "test-key");
    registry.add("voyager.google.base-url", () -> GOOGLE.baseUrl().toString());
  }

  @AfterAll
  static void stop() {
    GOOGLE.close();
  }

  static void villageWithGoogleRef(EmptyCatalogTestSupport test, UUID id) {
    test.insertPlace(id, "Bản có ảnh Google");
    test.jdbc.update("update place_category_links set category = 'VILLAGE' where place_id = ?", id);
    test.jdbc.update(
        "insert into place_provider_refs(place_id, provider, external_id) values (?, 'GOOGLE', 'X')", id);
  }

  @BeforeEach
  void fresh() {
    GOOGLE.reset();
    jdbc.update("delete from provider_photo_quota");
    villageWithGoogleRef(this, VILLAGE);
  }

  @Test
  void aVillageGetsGooglePhotosWithAttribution() {
    assertThat((Boolean) JsonPath.read(get("/api/places/" + VILLAGE), "$.providerPhotosAvailable")).isTrue();
    String body = get("/api/places/" + VILLAGE + "/provider-photos");
    assertThat(JsonPath.<List<String>>read(body, "$.photos[*].attributions[0].displayName")).contains("Trần B1");
  }

  @Test
  void aStoredCcPhotoStillWins() {
    jdbc.update(
        "insert into place_photos (id, place_id, position, source, source_page_url, thumb_source_url,"
            + " display_source_url, author, license, license_url, status, thumb_key, display_key)"
            + " values (gen_random_uuid(), ?, 0, 'WIKIMEDIA_COMMONS', 'p', 't', 'd', 'A', 'CC0-1.0', 'u',"
            + " 'STORED', 'k1', 'k2')",
        VILLAGE);
    assertThat(JsonPath.<List<Object>>read(get("/api/places/" + VILLAGE + "/provider-photos"), "$.photos")).isEmpty();
    assertThat(GOOGLE.requests).isEmpty();
  }

  /** TC-013 phần Google: có key thì báo cáo ghi {@code google.enabled = true}. */
  @Test
  void theCoverageReportSeesTheKey() {
    assertThat(facade.photoCoverage().googleEnabled()).isTrue();
  }
}
