package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** TC-012 (place-coverage): {@code voyager.google.photo-categories=HOTEL} thì Place VILLAGE không có ảnh Google. */
class ProviderPhotosHotelOnlyIntegrationTest extends EmptyCatalogTestSupport {
  static final FakeGooglePlaces GOOGLE = new FakeGooglePlaces();
  static final UUID VILLAGE = UUID.fromString("7e570000-0000-4000-8000-0000000000e8");

  @DynamicPropertySource
  static void google(DynamicPropertyRegistry registry) {
    registry.add("voyager.google.api-key", () -> "test-key");
    registry.add("voyager.google.base-url", () -> GOOGLE.baseUrl().toString());
    registry.add("voyager.google.photo-categories", () -> "HOTEL");
  }

  @AfterAll
  static void stop() {
    GOOGLE.close();
  }

  @Test
  void aVillageGetsNothingAndGoogleIsNotCalled() {
    ProviderPhotosCategoryIntegrationTest.villageWithGoogleRef(this, VILLAGE);

    assertThat((Boolean) JsonPath.read(get("/api/places/" + VILLAGE), "$.providerPhotosAvailable")).isFalse();
    assertThat(JsonPath.<List<Object>>read(get("/api/places/" + VILLAGE + "/provider-photos"), "$.photos")).isEmpty();
    assertThat(GOOGLE.requests).isEmpty();
  }
}
