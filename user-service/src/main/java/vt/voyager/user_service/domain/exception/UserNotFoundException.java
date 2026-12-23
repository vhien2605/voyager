package vt.voyager.user_service.domain.exception;

/** Dùng chung cho không tồn tại, bị khoá và đang chặn nhau để không lộ trường hợp nào. */
public class UserNotFoundException extends RuntimeException {
  public UserNotFoundException() {
    super("Không tìm thấy người dùng");
  }
}
