package vt.voyager.user_service.domain.value;

/** Đổi email của một hồ sơ, chỉ khi hồ sơ còn giữ {@code from}. */
public record EmailChange(UserId userId, String from, String to) {

  /** Tài khoản không còn email: trả địa chỉ lại, giữ một giá trị không trùng ai. */
  public static EmailChange released(UserId userId, String from) {
    return new EmailChange(userId, from, userId.value() + "@invalid");
  }
}
