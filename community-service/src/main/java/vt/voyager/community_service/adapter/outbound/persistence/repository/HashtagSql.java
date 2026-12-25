package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import vt.voyager.community_service.domain.value.Viewer;

/** Thẻ của bài: ghi cùng chữ của bài, đọc cho trang hashtag. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class HashtagSql {

  /** Thay mọi thẻ của bài; chạy sau khi đã khoá dòng bài hoặc trong giao dịch vừa tạo bài. */
  static void replace(
      JdbcClient jdbc, UUID postId, Instant postCreatedAt, Set<String> tags) {
    removeOfPost(jdbc, postId);
    if (tags.isEmpty()) {
      return;
    }
    jdbc.sql(
            "insert into post_hashtags (tag, post_id, created_at)"
                + " select t, :post, :at from unnest(:tags::text[]) t")
        .param("post", postId)
        .param("at", postCreatedAt.atOffset(ZoneOffset.UTC))
        .param("tags", tags.toArray(String[]::new))
        .update();
  }

  static void removeOfPost(JdbcClient jdbc, UUID postId) {
    jdbc.sql("delete from post_hashtags where post_id = :post").param("post", postId).update();
  }

  /**
   * Bài có thẻ này mà người xem thấy được ở danh sách, mới nhất trước.
   *
   * @param beforeAt giờ đăng của bài cuối trang trước; trống là trang đầu
   * @param row đọc một dòng của {@code posts}
   */
  static <T> List<T> posts(
      JdbcClient jdbc,
      Viewer viewer,
      String tag,
      Instant beforeAt,
      UUID beforeId,
      int limit,
      RowMapper<T> row) {
    var statement =
        jdbc.sql(
                "select p.* from post_hashtags h join posts p on p.id = h.post_id"
                    + " where h.tag = :tag and "
                    + PostVisibilitySql.VISIBLE
                    + (beforeAt == null ? "" : " and (h.created_at, h.post_id) < (:at, :id)")
                    + " order by h.created_at desc, h.post_id desc limit :limit")
            .param("tag", tag)
            .param("limit", limit);
    if (beforeAt != null) {
      statement =
          statement.param("at", beforeAt.atOffset(ZoneOffset.UTC)).param("id", beforeId);
    }
    return PostVisibilitySql.bind(statement, viewer).query(row).list();
  }
}
