package vt.voyager.place_service.domain.value;

import java.util.Objects;

/**
 * Mã của một bên ngoài cho Place, ví dụ {@code (GOOGLE, ChIJ…)}. Không bao giờ là Place ID và
 * không ra API công khai (RULE-09, ADR-007).
 */
public record ProviderReference(String provider, String externalId) {
  public static final String GOOGLE = "GOOGLE";

  public ProviderReference {
    Objects.requireNonNull(provider);
    Objects.requireNonNull(externalId);
  }
}
