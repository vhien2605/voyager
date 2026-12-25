package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.repository.ReactionRepository;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.ReactionTally;
import vt.voyager.community_service.domain.value.Reactor;
import vt.voyager.community_service.domain.value.ReactorCursor;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class ReactionRepositoryImpl implements ReactionRepository {
  private final JdbcClient jdbc;

  @Override
  public Optional<ReactionKind> find(UUID targetId, UserId user) {
    return jdbc.sql("select kind from reactions where target_id = :target and user_id = :user")
        .param("target", targetId)
        .param("user", user.value())
        .query((rs, row) -> ReactionKind.valueOf(rs.getString("kind")))
        .optional();
  }

  @Override
  public void put(UUID targetId, UUID postId, UserId user, ReactionKind kind, Instant at) {
    jdbc.sql(
            "insert into reactions (target_id, user_id, post_id, kind, created_at)"
                + " values (:target, :user, :post, :kind, :at)"
                + " on conflict (target_id, user_id) do update set kind = excluded.kind")
        .param("target", targetId)
        .param("user", user.value())
        .param("post", postId)
        .param("kind", kind.name())
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void remove(UUID targetId, UserId user) {
    jdbc.sql("delete from reactions where target_id = :target and user_id = :user")
        .param("target", targetId)
        .param("user", user.value())
        .update();
  }

  @Override
  public ReactionTally countOnPost(UUID postId, ReactionKind before, ReactionKind after) {
    // Cộng tại chỗ, không đọc rồi ghi lại, nên không mất lượt cộng nào (lost update).
    var statement =
        jdbc.sql(
                "update posts set like_count = like_count + :like,"
                    + " love_count = love_count + :love, haha_count = haha_count + :haha,"
                    + " wow_count = wow_count + :wow, sad_count = sad_count + :sad,"
                    + " angry_count = angry_count + :angry, revision = revision + 1"
                    + " where id = :id returning like_count, love_count, haha_count, wow_count,"
                    + " sad_count, angry_count, revision")
            .param("id", postId);
    for (var kind : ReactionKind.values()) {
      statement.param(
          kind.name().toLowerCase(Locale.ROOT),
          (kind == after ? 1 : 0) - (kind == before ? 1 : 0));
    }
    return statement
        .query(
            (rs, row) -> {
              var counts = new EnumMap<ReactionKind, Integer>(ReactionKind.class);
              for (var kind : ReactionKind.values()) {
                counts.put(kind, rs.getInt(kind.name().toLowerCase(Locale.ROOT) + "_count"));
              }
              return new ReactionTally(new ReactionCounts(counts), rs.getLong("revision"));
            })
        .single();
  }

  @Override
  public Map<UUID, ReactionKind> kindsOf(UserId user, Collection<UUID> targetIds) {
    return jdbc
        .sql(
            "select target_id, kind from reactions"
                + " where user_id = :user and target_id = any(:targets::uuid[])")
        .param("user", user.value())
        .param("targets", targetIds.stream().map(UUID::toString).toArray(String[]::new))
        .query(
            (rs, row) ->
                Map.entry(
                    rs.getObject("target_id", UUID.class),
                    ReactionKind.valueOf(rs.getString("kind"))))
        .list()
        .stream()
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  @Override
  public List<Reactor> newest(
      UUID targetId, ReactionKind kind, Set<UserId> excluded, ReactorCursor after, int limit) {
    var sql =
        new StringBuilder(
            "select user_id, kind, created_at from reactions where target_id = :target"
                + " and user_id <> all(:excluded::uuid[])");
    if (kind != null) {
      sql.append(" and kind = :kind");
    }
    if (after != null) {
      sql.append(" and (created_at, user_id) < (:at, :user)");
    }
    var statement =
        jdbc.sql(sql.append(" order by created_at desc, user_id desc limit :limit").toString())
            .param("target", targetId)
            .param(
                "excluded",
                excluded.stream().map(it -> it.value().toString()).toArray(String[]::new))
            .param("limit", limit);
    if (kind != null) {
      statement.param("kind", kind.name());
    }
    if (after != null) {
      statement
          .param("at", after.at().atOffset(ZoneOffset.UTC))
          .param("user", after.user().value());
    }
    return statement
        .query(
            (rs, row) ->
                new Reactor(
                    new UserId(rs.getObject("user_id", UUID.class)),
                    ReactionKind.valueOf(rs.getString("kind")),
                    rs.getObject("created_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  @Override
  public void removeAllOfPost(UUID postId) {
    jdbc.sql("delete from reactions where post_id = :post").param("post", postId).update();
  }
}
