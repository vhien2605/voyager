package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import vt.voyager.place_service.adapter.outbound.client.DisabledProviderPhotoSource;
import vt.voyager.place_service.domain.port.ProviderPhotoSource;

/** TC-025: không có key Google thì service vẫn chạy và không bao giờ báo có ảnh Google. */
@TestPropertySource(properties = "voyager.google.api-key=")
class NoGoogleKeyContextTest extends EmptyCatalogTestSupport {
  static final UUID CAFE = UUID.fromString("7e570000-0000-4000-8000-0000000000d1");

  @Autowired ProviderPhotoSource source;

  @Test
  void eligibleCafeHasNoProviderPhotosWithoutAKey() {
    insertPlace(CAFE, "Quán không key");
    jdbc.update(
        "insert into place_provider_refs(place_id, provider, external_id) values (?, 'GOOGLE', 'ChIJ-d1')",
        CAFE);

    assertThat(source).isInstanceOf(DisabledProviderPhotoSource.class);
    assertThat((Boolean) JsonPath.read(get("/api/places/" + CAFE), "$.providerPhotosAvailable"))
        .isFalse();
    assertThat(JsonPath.<List<Object>>read(get("/api/places/" + CAFE + "/provider-photos"), "$.photos"))
        .isEmpty();
  }
}
