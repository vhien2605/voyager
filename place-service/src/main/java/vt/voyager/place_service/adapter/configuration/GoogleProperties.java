package vt.voyager.place_service.adapter.configuration;

import java.net.URI;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import vt.voyager.place_service.domain.value.PlaceCategory;

/**
 * Google Places (ADR-006). Không có {@code apiKey} thì adapter và Google Link tắt (FR-011 tiêu chí 5,
 * place-coverage ADR-022). {@code photoCategories}: danh mục được lấy ảnh Google.
 */
@ConfigurationProperties("voyager.google")
public record GoogleProperties(
    String apiKey, URI baseUrl, int monthlyCallLimit, Set<PlaceCategory> photoCategories) {
  /** Không cấu hình thì mọi danh mục được lấy ảnh Google (place-coverage FR-008). */
  public GoogleProperties {
    photoCategories =
        photoCategories == null || photoCategories.isEmpty()
            ? EnumSet.allOf(PlaceCategory.class)
            : EnumSet.copyOf(photoCategories);
  }

  /** Có key thì ảnh Google và Google Link được bật. */
  public boolean enabled() {
    return apiKey != null && !apiKey.isBlank();
  }
}
