package vt.voyager.notification_service.domain.value;

/** Tên và ảnh để hiện; các trường trống khi không hỏi được user-service. */
public record Person(
    UserId userId, String username, String displayName, String url512, String url128) {

  public static Person unknown(UserId userId) {
    return new Person(userId, null, null, null, null);
  }
}
