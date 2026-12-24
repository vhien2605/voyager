package vt.voyager.user_service.domain.repository;

import java.time.Instant;
import java.util.Optional;
import vt.voyager.user_service.domain.value.OwnedUsername;
import vt.voyager.user_service.domain.value.UserId;
import vt.voyager.user_service.domain.value.Username;

public interface UsernameRepository {
  Optional<OwnedUsername> findByUser(UserId userId);

  /** Như {@link #findByUser} và giữ khoá User tới hết giao dịch, để hai lần đổi tên nối tiếp nhau. */
  Optional<OwnedUsername> lockByUser(UserId userId);

  /** Trả false nếu tên đã có chủ hoặc User đã có tên. */
  boolean assign(UserId userId, Username username);

  /** Chỉ đổi kiểu chữ của tên đang dùng. */
  void restyle(UserId userId, Username username);

  /**
   * Nhận tên mới và giữ tên cũ tới {@code heldUntil}. Trả false nếu tên mới đang được dùng hoặc
   * đang giữ cho người khác; khi đó người gọi phải huỷ giao dịch.
   */
  boolean replace(
      UserId userId, Username current, Username wanted, Instant now, Instant heldUntil);
}
