package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.community_service.application.dto.PostView;

public interface PostPort {
  PostView get(UUID me, boolean moderator, UUID postId);
}
