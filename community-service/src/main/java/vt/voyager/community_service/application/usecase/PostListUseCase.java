package vt.voyager.community_service.application.usecase;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.PostPage;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.Viewer;

/** Một trang của danh sách bài mới nhất trước: bảng tin, trang cá nhân, trang hashtag. */
@RequiredArgsConstructor
public class PostListUseCase {
  /** Bù cho bài bị bỏ vì người đăng bị khoá: nhiều nhất từng này lượt đọc cho một trang. */
  private static final int MAX_ROUNDS = 5;

  private final PostViewUseCase views;

  /**
   * Đọc tiếp cho đủ trang.
   *
   * @param read bài đứng sau một vị trí (trống là từ đầu), nhiều nhất từng này bài
   */
  public PostPage page(
      Viewer viewer,
      PostPosition after,
      int count,
      BiFunction<PostPosition, Integer, List<Post>> read) {
    var items = new ArrayList<PostView>();
    var position = after;
    for (int round = 0; round < MAX_ROUNDS && items.size() < count; round++) {
      int wanted = count - items.size();
      // Hỏi dư một bài để biết còn nữa không.
      var found = read.apply(position, wanted + 1);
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
