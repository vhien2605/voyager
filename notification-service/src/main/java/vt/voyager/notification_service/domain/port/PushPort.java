package vt.voyager.notification_service.domain.port;

import vt.voyager.notification_service.domain.value.CloseReason;
import vt.voyager.notification_service.domain.value.ConnectionRef;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.PushMessage;
import vt.voyager.notification_service.domain.value.UserId;
import java.util.List;

/** Sổ các kết nối đang mở, theo User. */
public interface PushPort {
  /** Trả false nếu người này đã đủ số kết nối. */
  boolean add(LoginSession session, ClientChannel channel);

  void remove(UserId user, String channelId);

  boolean isConnected(UserId user);

  void send(UserId user, PushMessage message);

  /** Chỉ gửi cho một tab. */
  void send(UserId user, String channelId, PushMessage message);

  List<ConnectionRef> connections();

  /** Trả false nếu kết nối không trả lời lần ping trước. */
  boolean ping(ConnectionRef connection);

  /** Đóng và gỡ khỏi sổ ngay. */
  void close(ConnectionRef connection, CloseReason reason);
}
