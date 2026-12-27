package vt.voyager.trip_service.domain.value;

import java.util.UUID;

/** Tên và ảnh của một User do user-service giữ; chỉ để hiển thị, không lưu ở trip-service. */
public record Person(UUID userId, String username, String displayName, String avatarUrl) {
  /** Không biết tên: user-service lỗi hoặc không trả (FR-016). */
  public static Person unknown(UUID userId) {
    return new Person(userId, null, null, null);
  }
}
