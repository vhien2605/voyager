package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.dto.CommentWriter;
import vt.voyager.community_service.application.port.outbound.CommentQueryPort;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.CommentCursor;
import vt.voyager.community_service.domain.value.CommentVisibility;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.UserId;
import java.util.HashMap;
import vt.voyager.community_service.application.dto.AttachmentView;

@Repository
@RequiredArgsConstructor
public class CommentQueryAdapter implements CommentQueryPort {
  private final JdbcClient jdbc;

  @Override
  public List<Comment> findVisible(CommentVisibility visibility, Collection<UUID> ids) {
    var statement =
        jdbc.sql(
                CommentRepositoryImpl.SELECT
                    + " where c.id = any(:ids::uuid[]) and "
                    + CommentVisibilitySql.VISIBLE)
            .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new));
    return CommentVisibilitySql.bind(statement, visibility)
        .query(CommentRepositoryImpl::comment)
        .list();
  }

  @Override
  public List<CommentWriter> writers(
      UUID postId, CommentVisibility visibility, Collection<UUID> only, int limit) {
    var sql =
        "select c.author_id, (select r.author_id from post_comments r where r.id = c.root_id)"
            + " root_writer from post_comments c where c.post_id = :post and "
            + CommentVisibilitySql.VISIBLE
            + (only == null ? "" : " and c.author_id = any(:only::uuid[])")
            + " order by c.created_at desc, c.id desc limit :limit";
    var statement = jdbc.sql(sql).param("post", postId).param("limit", limit);
    if (only != null) {
      statement = statement.param("only", only.stream().map(UUID::toString).toArray(String[]::new));
    }
    return CommentVisibilitySql.bind(statement, visibility)
        .query(
            (rs, row) -> {
              var root = rs.getObject("root_writer", UUID.class);
              return new CommentWriter(
                  new UserId(rs.getObject("author_id", UUID.class)),
                  root == null ? null : new UserId(root));
            })
        .list();
  }

  @Override
  public Map<UUID, List<Mention>> mentions(Collection<UUID> commentIds) {
    return MentionSql.of(jdbc, commentIds);
  }

  @Override
  public Map<UUID, AttachmentView> pictures(Collection<UUID> commentIds) {
    var found = new HashMap<UUID, AttachmentView>();
    jdbc.sql(
            "select comment_id, id as file_id, kind as file_kind, status as file_status, asset_id,"
                + " width, height, duration_ms, error_code from post_attachments"
                + " where comment_id = any(:ids::uuid[])")
        .param("ids", commentIds.stream().map(UUID::toString).toArray(String[]::new))
        .query(
            (rs, row) ->
                found.put(
                    rs.getObject("comment_id", UUID.class),
                    AttachmentQueryAdapter.attachment(rs)))
        .list();
    return found;
  }

  @Override
  public List<Comment> roots(
      UUID postId, CommentVisibility visibility, CommentCursor after, int limit) {
    return page(
        "c.post_id = :owner and c.root_id is null", "<", "desc", postId, visibility, after, limit);
  }

  @Override
  public List<Comment> replies(
      UUID rootId, CommentVisibility visibility, CommentCursor after, int limit) {
    return page("c.root_id = :owner", ">", "asc", rootId, visibility, after, limit);
  }

  private List<Comment> page(
      String of,
      String beyond,
      String direction,
      UUID owner,
      CommentVisibility visibility,
      CommentCursor after,
      int limit) {
    var sql =
        CommentRepositoryImpl.SELECT
            + " where "
            + of
            + " and "
            + CommentVisibilitySql.VISIBLE
            + (after == null ? "" : " and (c.created_at, c.id) " + beyond + " (:at, :last)")
            + " order by c.created_at "
            + direction
            + ", c.id "
            + direction
            + " limit :limit";
    var statement = jdbc.sql(sql).param("owner", owner).param("limit", limit);
    if (after != null) {
      statement = statement.param("at", after.createdAt().atOffset(ZoneOffset.UTC))
          .param("last", after.commentId());
    }
    return CommentVisibilitySql.bind(statement, visibility)
        .query(CommentRepositoryImpl::comment)
        .list();
  }
}
