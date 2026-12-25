package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.PostCard;

public interface PostCardPort {
  /** Mỗi mã một thẻ, theo thứ tự hỏi, mã lặp một lần. */
  List<PostCard> cards(UUID me, boolean moderator, List<UUID> ids);
}
