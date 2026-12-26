package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.PostPage;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.port.inbound.PostSearchPort;
import vt.voyager.community_service.application.port.outbound.SearchIndexPort;
import vt.voyager.community_service.application.port.outbound.SearchReadPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.SearchLimitException;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.value.ActionLimit;
import vt.voyager.community_service.domain.value.PostPageSize;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.PostWords;
import vt.voyager.community_service.domain.value.SearchQuery;
import vt.voyager.community_service.domain.value.UserId;

/** Tìm bài (ADR-005). Chỉ đọc, không mở giao dịch. */
@RequiredArgsConstructor
public class PostSearchUseCase implements PostSearchPort {
  private static final int MAX_ROUNDS = 5;

  private final PostAccessUseCase access;
  private final PostViewUseCase views;
  private final SearchIndexPort index;
  private final SearchReadPort read;
  private final ActionQuotaPort quota;
  private final Clock clock;

  @Override
  public PostPage posts(UUID me, String q, PostPosition after, Integer size) {
    var user = new UserId(me);
    quota
        .take(ActionLimit.SEARCH, user, clock.instant())
        .ifPresent(
            retryAt -> {
              throw new SearchLimitException(retryAt);
            });
    var viewer = access.viewer(user, false);
    var words = SearchQuery.of(q).words();
    int count = PostPageSize.of(size);

    var items = new ArrayList<PostView>();
    var position = after;
    for (int round = 0; round < MAX_ROUNDS && items.size() < count; round++) {
      // Hỏi dư vì chỉ mục rộng hơn bài đang hiện.
      var hits = index.posts(words, viewer, position, 2 * count);
      var matching =
          read
              .findPublished(viewer, hits.stream().map(PostPosition::postId).toList())
              .stream()
              // Bài đang chờ sửa có trong chỉ mục bằng cả hai bản: chỉ bản đang hiện được tính.
              .filter(it -> PostWords.of(it.text()).containsAll(words))
              .collect(Collectors.toMap(it -> it.id().value(), Function.identity()));
      var batch = new ArrayList<Post>();
      int used = 0;
      while (used < hits.size() && items.size() + batch.size() < count) {
        position = hits.get(used++);
        var post = matching.get(position.postId());
        if (post != null) {
          batch.add(post);
        }
      }
      items.addAll(views.of(viewer, batch));
      if (used == hits.size() && hits.size() < 2 * count) {
        return new PostPage(items, null);
      }
    }
    return new PostPage(items, position);
  }
}
