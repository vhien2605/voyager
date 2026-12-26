package vt.voyager.community_service.domain.value;

import java.util.HashSet;
import java.util.Set;
import vt.voyager.community_service.domain.aggregate.Post;

/**
 * Bình luận nào hiện với một người đã xem được bài; chỉ viết ở đây, điều kiện SQL phải khớp. Người
 * viết bị khoá được bỏ sau, khi hỏi tên.
 *
 * @param hiddenWriters người có bình luận bị ẩn: đang chặn nhau với người xem hoặc với chủ bài
 */
public record CommentVisibility(Set<UserId> hiddenWriters) {

  /**
   * @param authorCircle Circle của người đăng bài
   * @param reading đang đọc, không phải viết: lúc đó kiểm duyệt viên ở bài Công khai được bỏ qua việc
   *     mình chặn ai
   */
  public static CommentVisibility of(
      Viewer viewer, Post post, Circle authorCircle, boolean reading) {
    var hidden = new HashSet<>(authorCircle.blocked());
    if (!(reading && viewer.moderator() && post.visibility() == PostVisibility.PUBLIC)) {
      hidden.addAll(viewer.circle().blocked());
    }
    return new CommentVisibility(Set.copyOf(hidden));
  }

  /**
   * @param rootWriter người viết bình luận gốc; trống khi chính nó là gốc. Gốc bị ẩn thì cả nhánh ẩn.
   */
  public boolean shows(UserId writer, UserId rootWriter) {
    return !hiddenWriters.contains(writer)
        && (rootWriter == null || !hiddenWriters.contains(rootWriter));
  }
}
