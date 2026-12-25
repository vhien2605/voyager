package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.Reaction;
import vt.voyager.community_service.domain.repository.ReactionRepository;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionId;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.ReactionTally;

@Repository
@RequiredArgsConstructor
public class ReactionRepositoryImpl implements ReactionRepository {
  private final JdbcClient jdbc;

  @Override
  public Optional<Reaction> find(ReactionId id) {
    return jdbc.sql(
            "select post_id, kind, created_at from reactions"
                + " where target_id = :target and user_id = :user")
        .param("target", id.target())
        .param("user", id.user().value())
        .query(
            (rs, row) ->
                Reaction.reconstitute(
                    id,
                    rs.getObject("post_id", UUID.class),
                    ReactionKind.valueOf(rs.getString("kind")),
                    rs.getObject("created_at", OffsetDateTime.class).toInstant()))
        .optional();
  }

  @Override
  public void add(Reaction reaction) {
    jdbc.sql(
            "insert into reactions (target_id, user_id, post_id, kind, created_at)"
                + " values (:target, :user, :post, :kind, :at)")
        .param("target", reaction.id().target())
        .param("user", reaction.id().user().value())
        .param("post", reaction.postId())
        .param("kind", reaction.kind().name())
        .param("at", reaction.at().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void save(Reaction reaction) {
    jdbc.sql("update reactions set kind = :kind where target_id = :target and user_id = :user")
        .param("kind", reaction.kind().name())
        .param("target", reaction.id().target())
        .param("user", reaction.id().user().value())
        .update();
  }

  @Override
  public void remove(ReactionId id) {
    jdbc.sql("delete from reactions where target_id = :target and user_id = :user")
        .param("target", id.target())
        .param("user", id.user().value())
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
  public void removeAllOfPost(UUID postId) {
    jdbc.sql("delete from reactions where post_id = :post").param("post", postId).update();
  }
}
