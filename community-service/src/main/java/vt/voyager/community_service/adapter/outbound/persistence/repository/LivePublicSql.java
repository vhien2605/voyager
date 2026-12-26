package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import vt.voyager.community_service.domain.value.UserId;

/**
 * "Live public post": Công khai, đã hiện, không hỏng, người đăng không bị khoá. Chỉ viết ở đây, cho
 * mọi phép đếm, gợi ý và đề xuất. Bảng posts mang bí danh {@code p}.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class LivePublicSql {
  static final String LIVE_PUBLIC =
      "(p.visibility = 'PUBLIC' and p.published and not p.broken"
          + " and p.author_id not in (select unnest(:locked::uuid[])))";

  /** Gắn tham số của {@link #LIVE_PUBLIC}. */
  static StatementSpec bind(StatementSpec statement, Set<UserId> locked) {
    return statement.param(
        "locked", locked.stream().map(it -> it.value().toString()).toArray(String[]::new));
  }
}
