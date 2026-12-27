package vt.voyager.trip_service.domain.value;

import java.util.Objects;

/** Một Trip Destination: mã do place-service cấp và tên đọc được lúc chọn. */
public record DestinationRef(DestinationKind kind, String code, String name) {
  public DestinationRef {
    Objects.requireNonNull(kind);
    Objects.requireNonNull(code);
    Objects.requireNonNull(name);
  }

  public boolean sameAs(DestinationRef other) {
    return kind == other.kind && code.equals(other.code);
  }
}
