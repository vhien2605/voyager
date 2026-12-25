package vt.voyager.community_service.application.usecase;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.PostPage;
import vt.voyager.community_service.application.port.inbound.HashtagPort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.domain.value.Hashtags;
import vt.voyager.community_service.domain.value.PostPageSize;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.UserId;

/** Trang hashtag. Chỉ đọc, không mở giao dịch. */
@RequiredArgsConstructor
public class HashtagUseCase implements HashtagPort {
  private final PostAccessUseCase access;
  private final PostListUseCase pages;
  private final PostQueryPort queries;

  @Override
  public PostPage posts(UUID me, String tag, PostPosition after, Integer size) {
    var wantedTag = Hashtags.searched(tag);
    int count = PostPageSize.of(size);
    var viewer = access.viewer(new UserId(me), false);
    return pages.page(
        viewer,
        after,
        count,
        (position, limit) -> queries.tagged(viewer, wantedTag, position, limit));
  }
}
