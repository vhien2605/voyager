package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.dto.HashtagActivity;
import vt.voyager.community_service.application.dto.PostSourceRow;
import vt.voyager.community_service.application.port.outbound.IndexSourceQueryPort;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class IndexSourceAdapter implements IndexSourceQueryPort {
  /** Số người: mỗi người một lần, không tính người đăng, không tính cảm xúc ở bình luận. */
  private static final String POSTS =
      "select p.id, p.index_version, p.author_id, p.created_at, p.visibility, p.published,"
          + " p.broken, p.shared_post_id is not null as shared, p.body,"
          + " g.draft ->> 'text' as draft_text, g.draft ->> 'visibility' as draft_visibility,"
          + " (select count(*) from ("
          + "select r.user_id from reactions r where r.target_id = p.id and r.post_id = p.id"
          + " union select c.author_id from post_comments c where c.post_id = p.id"
          + " union select s.author_id from posts s where s.shared_post_id = p.id and s.published"
          + ") u where u.user_id <> p.author_id) as people"
          + " from posts p left join post_publishings g"
          + " on g.post_id = p.id and g.kind = 'EDIT' and g.state = 'WAITING'";

  private static final Duration WINDOW = Duration.ofDays(7);

  /** Thẻ đứng ngay sau {@code %s} có ít nhất một bài Công khai đang hiện: dừng ở bài đầu tiên. */
  private static final String NEXT_TAG =
      "select h.tag collate \"C\" as tag from post_hashtags h"
          + " where h.tag collate \"C\" > %s and exists (select 1 from posts p"
          + " where p.id = h.post_id and "
          + LivePublicSql.LIVE_PUBLIC
          + ") order by h.tag collate \"C\" limit 1";

  /**
   * Một trang thẻ chỉ đọc bài của các thẻ đó, nên đọc hết mọi trang là đi qua dữ liệu một lần.
   * {@code offset 0} giữ cho mỗi bài được tra theo chỉ mục, không quét cả bảng ở mỗi trang. Điểm:
   * mỗi người 1, giảm một nửa sau mỗi 2 ngày (172.800 giây) kể từ lần gần nhất.
   */
  private static final String ACTIVITY =
      "with recursive walk as (("
          + NEXT_TAG.formatted(":after")
          + ") union all select n.tag from walk g cross join lateral ("
          + NEXT_TAG.formatted("g.tag")
          + ") n),"
          + " page as materialized (select tag from walk limit :limit),"
          + " live as materialized ("
          + " select g.tag, v.id, v.author_id, v.created_at from page g"
          + " join post_hashtags h on h.tag collate \"C\" = g.tag"
          + " cross join lateral (select p.id, p.author_id, p.created_at from posts p"
          + " where p.id = h.post_id and "
          + LivePublicSql.LIVE_PUBLIC
          + " offset 0) v),"
          + " actions as ("
          + " select tag, author_id as person, created_at as at from live where created_at > :since"
          + " union all select l.tag, a.person, a.at from live l cross join lateral ("
          + " select r.user_id as person, r.created_at as at from reactions r"
          + " where r.post_id = l.id and r.target_id = l.id and r.created_at > :since"
          + " union all select c.author_id, c.created_at from post_comments c"
          + " where c.post_id = l.id and c.created_at > :since"
          + " union all select s.author_id, s.created_at from posts s"
          + " where s.shared_post_id = l.id and s.published and s.created_at > :since offset 0) a),"
          + " people as (select tag, person, max(at) as at from actions"
          + " where person not in (select unnest(:locked::uuid[])) group by tag, person)"
          + " select g.tag, count(x.person) as people, coalesce(sum(power(0.5,"
          + " extract(epoch from :now - x.at) / 172800)), 0)::float8 as score"
          + " from page g left join people x on x.tag = g.tag group by g.tag order by g.tag";

  private final JdbcClient jdbc;

  @Override
  public List<PostSourceRow> posts(Collection<UUID> ids) {
    return jdbc.sql(POSTS + " where p.id = any(:ids::uuid[]) order by p.id")
        .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new))
        .query(IndexSourceAdapter::row)
        .list();
  }

  @Override
  public List<PostSourceRow> postsAfter(UUID after, int limit) {
    var statement =
        jdbc.sql(
                POSTS
                    + (after == null ? "" : " where p.id > :after")
                    + " order by p.id limit :limit")
            .param("limit", limit);
    if (after != null) {
      statement = statement.param("after", after);
    }
    return statement.query(IndexSourceAdapter::row).list();
  }

  @Override
  public List<HashtagActivity> hashtags(
      String after, int limit, Set<UserId> locked, Instant now) {
    var statement =
        jdbc.sql(ACTIVITY)
            .param("after", after)
            .param("limit", limit)
            .param("now", now.atOffset(ZoneOffset.UTC))
            .param("since", now.minus(WINDOW).atOffset(ZoneOffset.UTC));
    return LivePublicSql.bind(statement, locked)
        .query(
            (rs, row) ->
                new HashtagActivity(
                    rs.getString("tag"), rs.getLong("people"), rs.getDouble("score")))
        .list();
  }

  private static PostSourceRow row(ResultSet rs, int row) throws SQLException {
    var draft = rs.getString("draft_visibility");
    return new PostSourceRow(
        rs.getObject("id", UUID.class),
        rs.getLong("index_version"),
        rs.getObject("author_id", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        PostVisibility.valueOf(rs.getString("visibility")),
        rs.getBoolean("published"),
        rs.getBoolean("broken"),
        rs.getBoolean("shared"),
        rs.getLong("people"),
        rs.getString("body"),
        rs.getString("draft_text"),
        draft == null ? null : PostVisibility.valueOf(draft));
  }
}
