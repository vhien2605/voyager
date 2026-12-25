package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.port.outbound.CommentQueryPort;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.CommentCursor;
import vt.voyager.community_service.domain.value.CommentVisibility;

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
