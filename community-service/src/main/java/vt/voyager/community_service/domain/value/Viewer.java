package vt.voyager.community_service.domain.value;

import java.util.HashSet;
import java.util.Set;
import vt.voyager.community_service.domain.aggregate.Post;

/** Người đang xem. Quyền xem bài chỉ viết ở đây; điều kiện SQL cho danh sách phải khớp luật này. */
public record Viewer(UserId user, Circle circle, boolean moderator) {

  /** Những người của phần đầu bảng tin: mình, bạn bè và người mình theo dõi. */
  public Set<UserId> acquaintances() {
    var people = new HashSet<>(circle.friends());
    people.addAll(circle.following());
    people.add(user);
    return people;
  }

  /**
   * @param authorPresent người đăng không bị khoá
   * @param byLink mở đúng một bài bằng địa chỉ của nó, không phải qua danh sách
   */
  public Access access(Post post, boolean authorPresent, boolean byLink) {
    var author = post.authorId();
    if (author.equals(user)) {
      return Access.FULL;
    }
    // Bài chưa vào chỉ mục tìm kiếm thì chỉ người đăng thấy, kiểm duyệt viên cũng không.
    if (!authorPresent || post.broken() || !post.published()) {
      return Access.NONE;
    }
    boolean visible =
        switch (post.visibility()) {
          case PUBLIC -> true;
          case FRIENDS -> circle.friends().contains(author);
          case ONLY_ME -> false;
        };
    if (!circle.blocked().contains(author)) {
      return visible ? Access.FULL : Access.NONE;
    }
    // Kiểm duyệt viên mở bằng link bài Công khai thì bỏ qua việc chặn nhau, để đọc và gỡ.
    return moderator && byLink && post.visibility() == PostVisibility.PUBLIC
        ? Access.READ_ONLY
        : Access.NONE;
  }
}
