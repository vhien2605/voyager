package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.dto.OwnSignals;
import vt.voyager.community_service.application.port.outbound.FeedSignalsPort;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Ba câu gom tín hiệu, đi theo chỉ mục reactions_by_user, post_comments_by_author và
 * posts_shares_by_author. Bài chia sẻ chưa hiện không tính (N28).
 */
@Repository
@RequiredArgsConstructor
public class FeedSignalsAdapter implements FeedSignalsPort {
  private static final int MAX_SIGNALS = 100;

  private static final String MINE =
      """
      with a as (
       (select post_id, created_at at from reactions where user_id = :me and target_id = post_id
        order by created_at desc limit 200)
       union all (select post_id, created_at from post_comments where author_id = :me
        order by created_at desc limit 200)
       union all (select shared_post_id, created_at from posts where author_id = :me
        and shared_post_id is not null and published order by created_at desc limit 200)),
      r as (select post_id, max(at) at from a group by 1 order by 2 desc limit 200)
      select p.author_id, array(select tag from post_hashtags h where h.post_id = p.id order by tag)
      from r join posts p on p.id = r.post_id where p.author_id <> :me order by r.at desc, p.id
      """;

  private static final String SEEN =
      """
      select p.id from (
       select post_id from reactions where user_id = :me and target_id = post_id
        and created_at > :since
       union select post_id from post_comments where author_id = :me and created_at > :since
       union select shared_post_id from posts where author_id = :me and shared_post_id is not null
        and published and created_at > :since) x
      join posts p on p.id = x.post_id where p.created_at > :since and p.author_id <> :me
      """;

  private static final String FRIENDS =
      """
      select post_id from (
       select f.id u, x.post_id, x.at, row_number() over (partition by f.id order by x.at desc) k
       from unnest(:friends::uuid[]) f(id) cross join lateral (
        (select post_id, created_at at from reactions r where r.user_id = f.id
         and r.target_id = r.post_id and r.created_at > :since order by created_at desc limit 20)
        union all (select post_id, created_at from post_comments c where c.author_id = f.id
         and c.created_at > :since order by created_at desc limit 20)
        union all (select shared_post_id, created_at from posts p where p.author_id = f.id
         and p.shared_post_id is not null and p.published and p.created_at > :since
         order by created_at desc limit 20)) x) y
      where k <= 20 group by 1 order by count(distinct u) desc, max(at) desc, post_id limit 2000
      """;

  private final JdbcClient jdbc;

  @Override
  public OwnSignals mine(UserId me) {
    var hashtags = new LinkedHashSet<String>();
    var authors = new LinkedHashSet<UUID>();
    RowCallbackHandler collect =
        rs -> {
          authors.add(rs.getObject(1, UUID.class));
          hashtags.addAll(List.of((String[]) rs.getArray(2).getArray()));
        };
    jdbc.sql(MINE).param("me", me.value()).query(collect);
    return new OwnSignals(
        hashtags.stream().limit(MAX_SIGNALS).toList(),
        authors.stream().limit(MAX_SIGNALS).toList());
  }

  @Override
  public Set<UUID> seen(UserId me, Instant since) {
    return new HashSet<>(
        jdbc.sql(SEEN)
            .param("me", me.value())
            .param("since", Timestamp.from(since))
            .query(UUID.class)
            .list());
  }

  @Override
  public List<UUID> friendPosts(Set<UserId> friends, Instant since) {
    return jdbc.sql(FRIENDS)
        .param("friends", friends.stream().map(it -> it.value().toString()).toArray(String[]::new))
        .param("since", Timestamp.from(since))
        .query(UUID.class)
        .list();
  }
}
