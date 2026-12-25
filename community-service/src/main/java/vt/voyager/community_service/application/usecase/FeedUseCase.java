package vt.voyager.community_service.application.usecase;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.FeedPage;
import vt.voyager.community_service.application.dto.PostPage;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.port.inbound.FeedPort;
import vt.voyager.community_service.application.port.outbound.FeedQueryPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.value.FeedCursor;
import vt.voyager.community_service.domain.value.FeedSection;
import vt.voyager.community_service.domain.value.PostPageSize;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Bảng tin (ADR-001) và bài của một người. Chỉ đọc, không mở giao dịch. */
@RequiredArgsConstructor
public class FeedUseCase implements FeedPort {
  /** Bù cho bài bị bỏ vì người đăng bị khoá: nhiều nhất từng này lượt đọc cho một trang. */
  private static final int MAX_ROUNDS = 5;

  /**
   * Từ số người này trở xuống thì hỏi thẳng từng người, không lọc trong các bài mới nhất trước. Đo
   * 2026-12-25 trên 200.000 bài của 10.000 người, trang 10 bài, trung vị (bước 1 / bước 2): 10 người
   * 1,9 / 0,9 ms (bước 1 chỉ được 1 bài); 30 người 1,4 / 1,4 ms (3 bài); 60 người 1,6 / 2,4 ms (đủ
   * trang); 100 người 2,2 / 2,7 ms; 1.500 người 2,1 / 21 ms.
   */
  private static final int FEW_AUTHORS = 50;

  private final PostAccessUseCase access;
  private final PostViewUseCase views;
  private final FeedQueryPort lists;
  private final UserDirectoryPort directory;

  @Override
  public FeedPage feed(UUID me, FeedCursor cursor, Integer size) {
    int count = PostPageSize.of(size);
    var viewer = access.viewer(new UserId(me), false);
    var circle = viewer.circle();
    boolean emptyCircle = circle.friends().isEmpty() && circle.following().isEmpty();
    var acquaintances = viewer.acquaintances();
    var section = cursor == null ? FeedSection.CIRCLE : cursor.section();
    var page =
        page(viewer, section, acquaintances, cursor == null ? null : cursor.after(), count);
    // Phần đầu không có gì để xem: trang đầu đã là phần PUBLIC.
    if (cursor == null && page.items().isEmpty() && page.next() == null) {
      section = FeedSection.PUBLIC;
      page = page(viewer, section, acquaintances, null, count);
    }
    FeedCursor next = null;
    if (page.next() != null) {
      next = new FeedCursor(section, page.next());
    } else if (section == FeedSection.CIRCLE) {
      next = new FeedCursor(FeedSection.PUBLIC, null);
    }
    return new FeedPage(section, page.items(), next, emptyCircle);
  }

  @Override
  public PostPage ofAuthor(UUID me, UUID authorId, PostPosition after, Integer size) {
    int count = PostPageSize.of(size);
    var viewer = access.viewer(new UserId(me), false);
    var author = new UserId(authorId);
    // Đang chặn nhau, bị khoá, không tồn tại: trả lời như nhau.
    if (!author.equals(viewer.id())
        && (viewer.circle().blocked().contains(author)
            || !directory.require(List.of(author)).containsKey(author))) {
      throw new PostUnavailableException();
    }
    return fill(
        viewer,
        after,
        count,
        (position, limit) -> lists.byAuthors(viewer, Set.of(author), position, limit));
  }

  private PostPage page(
      Viewer viewer,
      FeedSection section,
      Set<UserId> acquaintances,
      PostPosition after,
      int count) {
    BiFunction<PostPosition, Integer, List<Post>> read =
        switch (section) {
          case CIRCLE -> (position, limit) -> circle(viewer, acquaintances, position, limit);
          case PUBLIC ->
              (position, limit) -> lists.fromOthers(viewer, acquaintances, position, limit);
        };
    return fill(viewer, after, count, read);
  }

  private List<Post> circle(Viewer viewer, Set<UserId> authors, PostPosition after, int limit) {
    if (authors.size() > FEW_AUTHORS) {
      var recent = lists.amongNewest(viewer, authors, after, limit);
      if (recent.size() == limit) {
        return recent;
      }
    }
    return lists.byAuthors(viewer, authors, after, limit);
  }

  /** Đọc tiếp cho đủ trang; mỗi lượt hỏi dư một bài để biết còn nữa không. */
  private PostPage fill(
      Viewer viewer,
      PostPosition after,
      int count,
      BiFunction<PostPosition, Integer, List<Post>> read) {
    var items = new ArrayList<PostView>();
    var position = after;
    for (int round = 0; round < MAX_ROUNDS && items.size() < count; round++) {
      int wanted = count - items.size();
      var found = read.apply(position, wanted + 1);
      var batch = found.subList(0, Math.min(wanted, found.size()));
      items.addAll(views.of(viewer, batch));
      if (found.size() <= wanted) {
        return new PostPage(items, null);
      }
      position = new PostPosition(batch.getLast().createdAt(), batch.getLast().id());
    }
    return new PostPage(items, position);
  }
}
