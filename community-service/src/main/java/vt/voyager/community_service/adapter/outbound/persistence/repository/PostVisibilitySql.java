package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Điều kiện xem của mọi danh sách, chỉ viết ở đây; khớp với {@link Viewer#access} khi không mở bằng
 * link. Bảng posts mang bí danh {@code p}. Người đăng bị khoá được bỏ sau, khi hỏi tên. Bài chưa vào
 * chỉ mục tìm kiếm ({@code published} sai) chỉ người đăng thấy.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class PostVisibilitySql {
  // "in (select unnest(…))" được băm một lần cho cả câu. Viết "= any(:friends::uuid[])" thì kế hoạch
  // chung đổi mảng chữ sang uuid[] lại cho từng dòng (500 bạn: khoảng 55 µs mỗi dòng).
  static final String VISIBLE =
      "(p.author_id = :me or (p.published and not p.broken"
          + " and p.author_id not in (select unnest(:blocked::uuid[]))"
          + " and (p.visibility = 'PUBLIC' or (p.visibility = 'FRIENDS'"
          + " and p.author_id in (select unnest(:friends::uuid[]))))))";

  /** Gắn ba tham số của {@link #VISIBLE}. */
  static StatementSpec bind(StatementSpec statement, Viewer viewer) {
    return statement
        .param("me", viewer.user().value())
        .param("friends", array(viewer.circle().friends()))
        .param("blocked", array(viewer.circle().blocked()));
  }

  private static String[] array(Set<UserId> users) {
    return users.stream().map(it -> it.value().toString()).toArray(String[]::new);
  }
}
