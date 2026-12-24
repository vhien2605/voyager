package vt.voyager.user_service.domain.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import vt.voyager.user_service.domain.value.AccountEvent;
import vt.voyager.user_service.domain.value.CredentialChange;
import vt.voyager.user_service.domain.value.SessionLogout;
import vt.voyager.user_service.domain.value.UserId;

public interface IdentityProviderPort {
  /** Có thể trả thêm thay đổi cũ hơn {@code since}; bên gọi tự lọc. */
  List<CredentialChange> passwordChangesSince(Instant since);

  /** Đăng nhập, đăng xuất, đổi và đặt lại mật khẩu; có thể trả thêm sự kiện cũ hơn. */
  List<AccountEvent> accountEventsSince(Instant since);

  /** Phiên đã đăng xuất; có thể trả thêm lần cũ hơn {@code since}. */
  List<SessionLogout> logoutsSince(Instant since);

  /**
   * Email hiện tại của tài khoản; rỗng nếu tài khoản không còn hoặc không có email. Ném {@code
   * IdentityProviderUnavailableException} khi không hỏi được.
   */
  Optional<String> emailOf(UserId userId);
}
