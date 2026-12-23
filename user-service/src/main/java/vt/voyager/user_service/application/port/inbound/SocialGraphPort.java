package vt.voyager.user_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.user_service.application.dto.ConnectionsQuery;
import vt.voyager.user_service.application.dto.FriendRequestsQuery;
import vt.voyager.user_service.application.dto.PeopleListResult;

public interface SocialGraphPort {
  /** Trả quan hệ sau khi mời: OUTGOING, hoặc FRIENDS nếu bên kia đã mời trước. */
  String invite(UUID me, UUID other);

  void accept(UUID me, UUID sender);

  /** Huỷ nếu mình là người gửi, từ chối nếu mình là người nhận. */
  void removeRequest(UUID me, UUID other);

  void unfriend(UUID me, UUID other);

  PeopleListResult requests(FriendRequestsQuery query);

  void follow(UUID me, UUID other);

  void unfollow(UUID me, UUID other);

  /** Ai xem được hồ sơ đầy đủ mới xem được danh sách. */
  PeopleListResult connections(ConnectionsQuery query);

  /** Xoá luôn lời mời, bạn bè và theo dõi giữa hai người. */
  void block(UUID me, UUID other);

  void unblock(UUID me, UUID other);

  PeopleListResult blocked(UUID me, int page, int size);
}
