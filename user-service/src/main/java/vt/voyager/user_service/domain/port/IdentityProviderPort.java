package vt.voyager.user_service.domain.port;

import java.time.Instant;
import java.util.List;
import vt.voyager.user_service.domain.value.AccountEvent;
import vt.voyager.user_service.domain.value.CredentialChange;

public interface IdentityProviderPort {
  /** Có thể trả thêm thay đổi cũ hơn {@code since}; bên gọi tự lọc. */
  List<CredentialChange> passwordChangesSince(Instant since);

  /** Đăng nhập, đăng xuất, đổi và đặt lại mật khẩu; có thể trả thêm sự kiện cũ hơn. */
  List<AccountEvent> accountEventsSince(Instant since);
}
