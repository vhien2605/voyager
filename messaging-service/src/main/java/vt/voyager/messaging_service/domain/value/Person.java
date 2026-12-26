package vt.voyager.messaging_service.domain.value;

/** Tên và ảnh để hiện; các trường trống khi tài khoản bị khoá, không có hoặc không hỏi được. */
public record Person(
    UserId userId, String username, String displayName, String url512, String url128) {

  public static Person unknown(UserId userId) {
    return new Person(userId, null, null, null, null);
  }
}
