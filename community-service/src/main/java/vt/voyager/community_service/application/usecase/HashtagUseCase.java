package vt.voyager.community_service.application.usecase;

import java.util.ArrayList;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.PostPage;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.port.inbound.HashtagPort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.domain.value.Hashtags;
import vt.voyager.community_service.domain.value.PostPageSize;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.UserId;

/** Trang hashtag. Chỉ đọc, không mở giao dịch. */
@RequiredArgsConstructor
public class HashtagUseCase implements HashtagPort {
  /** Như bảng tin: nhiều nhất từng này lượt đọc bù cho bài của người bị khoá. */
  private static final int MAX_ROUNDS = 5;

  private final PostAccessUseCase access;
  private final PostViewUseCase views;
  private final PostQueryPort queries;

  @Override
  public PostPage posts(UUID me, String tag, PostPosition after, Integer size) {
    var wantedTag = Hashtags.searched(tag);
    int count = PostPageSize.of(size);
    var viewer = access.viewer(new UserId(me), false);
    var items = new ArrayList<PostView>();
    var position = after;
    for (int round = 0; round < MAX_ROUNDS && items.size() < count; round++) {
      int wanted = count - items.size();
      // Hỏi dư một bài để biết còn nữa không.
      var found = queries.tagged(viewer, wantedTag, position, wanted + 1);
      var batch = found.subList(0, Math.min(wanted, found.size()));
      items.addAll(views.of(viewer, batch));
      if (found.size() <= wanted) {
        return new PostPage(items, null);
      }
      position = new PostPosition(batch.getLast().createdAt(), batch.getLast().id().value());
    }
    return new PostPage(items, position);
  }
}
