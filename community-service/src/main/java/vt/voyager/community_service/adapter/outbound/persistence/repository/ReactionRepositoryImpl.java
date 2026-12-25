package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.Reaction;
import vt.voyager.community_service.domain.repository.ReactionRepository;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ReactionId;
import vt.voyager.community_service.domain.value.ReactionKind;
import java.util.List;
import vt.voyager.community_service.domain.value.CommentId;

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
                    new PostId(rs.getObject("post_id", UUID.class)),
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
        .param("post", reaction.postId().value())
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
  public void removeAllOfPost(PostId post) {
    jdbc.sql("delete from reactions where post_id = :post").param("post", post.value()).update();
  }

  @Override
  public void removeAllOfComments(PostId post, List<CommentId> comments) {
    jdbc.sql("delete from reactions where post_id = :post and target_id = any(:ids::uuid[])")
        .param("post", post.value())
        .param("ids", comments.stream().map(it -> it.value().toString()).toArray(String[]::new))
        .update();
  }
}
