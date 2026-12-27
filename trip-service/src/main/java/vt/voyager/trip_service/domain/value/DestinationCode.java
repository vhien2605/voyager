package vt.voyager.trip_service.domain.value;

import java.util.Objects;

/** Điểm đến người dùng chọn, trước khi tra tên ở place-service. */
public record DestinationCode(DestinationKind kind, String code) {
  public DestinationCode {
    Objects.requireNonNull(kind);
    Objects.requireNonNull(code);
  }
}
