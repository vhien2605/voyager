package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import vt.voyager.community_service.domain.value.CommentVisibility;

/**
 * Điều kiện hiện bình luận, chỉ viết ở đây; khớp với {@link CommentVisibility#shows}. Bảng
 * post_comments mang bí danh {@code c}.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class CommentVisibilitySql {
  static final String VISIBLE =
      "c.author_id <> all(:hidden::uuid[]) and (c.root_id is null or exists (select 1 from"
          + " post_comments r where r.id = c.root_id and r.author_id <> all(:hidden::uuid[])))";

  /** Gắn tham số của {@link #VISIBLE}. */
  static StatementSpec bind(StatementSpec statement, CommentVisibility visibility) {
    return statement.param(
        "hidden",
        visibility.hiddenWriters().stream()
            .map(it -> it.value().toString())
            .toArray(String[]::new));
  }
}
