package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.application.dto.Reactor;
import vt.voyager.community_service.application.port.outbound.ReactionQueryPort;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.ReactorCursor;
import vt.voyager.community_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class ReactionQueryAdapter implements ReactionQueryPort {
  private final JdbcClient jdbc;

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
}
