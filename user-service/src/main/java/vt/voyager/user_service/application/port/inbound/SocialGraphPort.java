package vt.voyager.user_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.user_service.application.dto.FriendRequestsQuery;
import vt.voyager.user_service.application.dto.FriendRequestsResult;

public interface SocialGraphPort {
  /** Trả quan hệ sau khi mời: OUTGOING, hoặc FRIENDS nếu bên kia đã mời trước. */
  String invite(UUID me, UUID other);

  void accept(UUID me, UUID sender);

  /** Huỷ nếu mình là người gửi, từ chối nếu mình là người nhận. */
  void removeRequest(UUID me, UUID other);

  void unfriend(UUID me, UUID other);

  FriendRequestsResult requests(FriendRequestsQuery query);
}
