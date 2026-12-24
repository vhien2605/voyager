package vt.voyager.notification_service.application.port.inbound;

import vt.voyager.notification_service.application.dto.IssuedTicket;
import vt.voyager.notification_service.domain.port.ClientChannel;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.UserId;
import java.util.Optional;
import java.util.Set;

public interface RealtimePort {
  IssuedTicket issueTicket(LoginSession session);

  /** Rỗng nếu vé sai, hết hạn, đã dùng hoặc phiên đã bị thu hồi. */
  Optional<LoginSession> redeem(String ticket);

  /** Quá số kết nối cho phép thì đóng ngay kết nối mới và trả false. */
  boolean connect(LoginSession session, ClientChannel channel);

  void disconnect(UserId user, String channelId);

  boolean isConnected(UserId user);

  void send(UserId user, String type, Object data);

  /**
   * Đóng kết nối của phiên bị thu hồi, hoặc tất cả nếu đã lâu không kiểm được. Trả về những người
   * có phiên bị thu hồi.
   */
  Set<UserId> closeRevoked();

  /** Ping mọi kết nối, gỡ kết nối không trả lời lần trước. */
  void ping();
}
