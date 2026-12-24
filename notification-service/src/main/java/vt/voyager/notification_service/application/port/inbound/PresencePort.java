package vt.voyager.notification_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.notification_service.domain.value.UserId;

/** Trạng thái online. Các việc đẩy tin chạy sau, và không ném lỗi ra người gọi. */
public interface PresencePort {
  boolean visible(UUID me);

  void changeVisibility(UUID me, boolean visible);

  /** Một tab vừa được ghi vào sổ kết nối. */
  void connected(UserId user, String channelId);

  /** Một tab vừa rời sổ kết nối. */
  void disconnected(UserId user);

  /** Một kết nối của người này vừa bị đóng vì phiên bị thu hồi. */
  void sessionRevoked(UserId user);

  /** Kết bạn, huỷ hoặc chặn; {@code ended} khi hai người không còn được thấy nhau. */
  void relationshipChanged(UserId one, UserId other, boolean ended);

  /** Gọi định kỳ. */
  void tick();
}
