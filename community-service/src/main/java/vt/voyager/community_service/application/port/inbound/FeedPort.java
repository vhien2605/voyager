package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.community_service.application.dto.FeedPage;
import vt.voyager.community_service.application.dto.PostPage;
import vt.voyager.community_service.domain.value.FeedCursor;
import vt.voyager.community_service.domain.value.PostPosition;

public interface FeedPort {
  FeedPage feed(UUID me, FeedCursor cursor, Integer size);

  PostPage ofAuthor(UUID me, UUID authorId, PostPosition after, Integer size);
}
