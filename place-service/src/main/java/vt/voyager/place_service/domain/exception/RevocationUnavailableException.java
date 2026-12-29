package vt.voyager.place_service.domain.exception;

/** Không hỏi được danh sách thu hồi phiên. */
public class RevocationUnavailableException extends RuntimeException {
  public RevocationUnavailableException(Throwable cause) {
    super("Chưa kiểm được phiên đăng nhập, hãy thử lại", cause);
  }
}
