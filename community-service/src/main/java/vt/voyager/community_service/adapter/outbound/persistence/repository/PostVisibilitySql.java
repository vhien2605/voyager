package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Điều kiện xem của mọi danh sách, chỉ viết ở đây; khớp với {@link Viewer#access} khi không mở bằng
 * link. Bảng posts mang bí danh {@code p}. Người đăng bị khoá được bỏ sau, khi hỏi tên.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class PostVisibilitySql {
  static final String VISIBLE =
      "(p.author_id = :me or (not p.broken and p.author_id <> all(:blocked::uuid[])"
          + " and (p.visibility = 'PUBLIC'"
          + " or (p.visibility = 'FRIENDS' and p.author_id = any(:friends::uuid[])))))";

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
