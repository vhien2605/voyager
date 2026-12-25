package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** FR-011, FR-012 qua HTTP thật: endpoint provider-photos với Google giả và quota trong DB. */
class ProviderPhotosIntegrationTest extends EmptyCatalogTestSupport {
  static final FakeGooglePlaces GOOGLE = new FakeGooglePlaces();
  static final UUID CAFE = UUID.fromString("7e570000-0000-4000-8000-0000000000e1");

  @DynamicPropertySource
  static void google(DynamicPropertyRegistry registry) {
    registry.add("voyager.google.api-key", () -> "test-key");
    registry.add("voyager.google.base-url", () -> GOOGLE.baseUrl().toString());
  }

  @AfterAll
  static void stop() {
    GOOGLE.close();
  }

  @BeforeEach
  void fresh() {
    GOOGLE.reset();
    jdbc.update("delete from provider_photo_quota");
    clock.set(Instant.parse("2026-12-25T03:00:00Z"));
    insertPlace(CAFE, "Quán có ảnh Google");
  }

  @Test
  void eligibleCafeGetsThreeGooglePhotosAndSpendsFourCalls() {
    jdbc.update(
        "insert into place_provider_refs(place_id, provider, external_id) values (?, 'GOOGLE', 'X')",
        CAFE);

    assertThat((Boolean) JsonPath.read(get("/api/places/" + CAFE), "$.providerPhotosAvailable"))
        .isTrue();
    String body = get("/api/places/" + CAFE + "/provider-photos");

    assertThat(JsonPath.<List<String>>read(body, "$.photos[*].url"))
        .containsExactly("https://lh3.example/P1", "https://lh3.example/P2", "https://lh3.example/P3");
    assertThat((Integer) JsonPath.read(body, "$.photos[0].widthPx")).isEqualTo(4001);
    assertThat((Integer) JsonPath.read(body, "$.photos[0].heightPx")).isEqualTo(3001);
    assertThat((String) JsonPath.read(body, "$.photos[0].attributions[0].displayName"))
        .isEqualTo("Trần B1");
    assertThat((String) JsonPath.read(body, "$.photos[0].attributions[0].uri"))
        .isEqualTo("https://maps.google.com/b1");
    assertThat(body).doesNotContain("places/X").doesNotContain("\"X\"");
    assertThat(
            jdbc.queryForObject(
                "select calls from provider_photo_quota where month = '2026-12'", Integer.class))
        .isEqualTo(4);
  }

  @Test
  void placeWithoutGoogleRefNeverCallsGoogle() {
    assertThat((Boolean) JsonPath.read(get("/api/places/" + CAFE), "$.providerPhotosAvailable"))
        .isFalse();
    assertThat(JsonPath.<List<Object>>read(get("/api/places/" + CAFE + "/provider-photos"), "$.photos"))
        .isEmpty();
    assertThat(GOOGLE.requests).isEmpty();
  }

  @Test
  void googleErrorIsAnEmptyListNotAnError() {
    jdbc.update(
        "insert into place_provider_refs(place_id, provider, external_id) values (?, 'GOOGLE', 'X')",
        CAFE);
    GOOGLE.status = 403;

    assertThat(JsonPath.<List<Object>>read(get("/api/places/" + CAFE + "/provider-photos"), "$.photos"))
        .isEmpty();
  }
}
