package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Người được nhắc của bài và bình luận, ghi cùng chữ sau khi đã khoá dòng bài. Nguồn là mã bài hoặc
 * bình luận.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class MentionSql {

  /** Theo nguồn, mỗi nguồn xếp theo số; nguồn không nhắc ai thì vắng. */
  static Map<UUID, List<Mention>> of(JdbcClient jdbc, Collection<UUID> sourceIds) {
    var found = new HashMap<UUID, List<Mention>>();
    jdbc.sql(
            "select source_id, number, user_id from mentions"
                + " where source_id = any(:ids::uuid[]) order by source_id, number")
        .param("ids", sourceIds.stream().map(UUID::toString).toArray(String[]::new))
        .query(
            rs -> {
              found
                  .computeIfAbsent(rs.getObject("source_id", UUID.class), it -> new ArrayList<>())
                  .add(
                      new Mention(
                          rs.getInt("number"),
                          new UserId(rs.getObject("user_id", UUID.class))));
            });
    return found;
  }

  static void replace(JdbcClient jdbc, UUID sourceId, UUID postId, List<Mention> mentions) {
    jdbc.sql("delete from mentions where source_id = :source").param("source", sourceId).update();
    if (mentions.isEmpty()) {
      return;
    }
    jdbc.sql(
            "insert into mentions (source_id, number, user_id, post_id)"
                + " select :source, m.number, m.user_id, :post"
                + " from unnest(:numbers::int[], :users::uuid[]) m(number, user_id)")
        .param("source", sourceId)
        .param("post", postId)
        .param("numbers", mentions.stream().map(Mention::number).toArray(Integer[]::new))
        .param(
            "users",
            mentions.stream().map(it -> it.user().value().toString()).toArray(String[]::new))
        .update();
  }

  static void removeOfSources(JdbcClient jdbc, Collection<UUID> sourceIds) {
    jdbc.sql("delete from mentions where source_id = any(:ids::uuid[])")
        .param("ids", sourceIds.stream().map(UUID::toString).toArray(String[]::new))
        .update();
  }

  /** Cả của bài lẫn của mọi bình luận dưới bài. */
  static void removeOfPost(JdbcClient jdbc, UUID postId) {
    jdbc.sql("delete from mentions where post_id = :post").param("post", postId).update();
  }
}
