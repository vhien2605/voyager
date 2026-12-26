package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.community_service.application.dto.PostPage;
import vt.voyager.community_service.domain.value.PostPosition;

public interface HashtagPort {
  PostPage posts(UUID me, String tag, PostPosition after, Integer size);
}
