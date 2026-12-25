package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.domain.value.CommentCursor;
import vt.voyager.community_service.domain.value.CommentVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class CommentRepositoryImpl implements CommentRepository {
  private static final String SELECT = "select c.* from post_comments c";

  private final JdbcClient jdbc;

  @Override
  public void add(Comment comment) {
    // Hai lần gửi cùng mã, câu trả lời mồ côi: người gọi đã khoá dòng bài; unique (author_id,
    // client_comment_id) là lớp chặn cuối.
    jdbc.sql(
            "insert into post_comments (id, post_id, root_id, author_id, client_comment_id, body,"
                + " version, created_at)"
                + " values (:id, :post, :root::uuid, :author, :client, :body, :version, :created)")
        .param("id", comment.id())
        .param("post", comment.postId())
        .param("root", comment.rootId() == null ? null : comment.rootId().toString())
        .param("author", comment.authorId().value())
        .param("client", comment.clientCommentId())
        .param("body", comment.text())
        .param("version", comment.version())
        .param("created", at(comment.createdAt()))
        .update();
    addToPost(comment.postId(), 1);
    if (comment.rootId() != null) {
      addToRoot(comment.rootId(), 1);
    }
  }

  @Override
  public Optional<Comment> find(UUID id) {
    return jdbc.sql(SELECT + " where c.id = :id")
        .param("id", id)
        .query(CommentRepositoryImpl::comment)
        .optional();
  }

  @Override
  public Optional<Comment> findSent(UserId author, UUID clientCommentId) {
    return jdbc.sql(SELECT + " where c.author_id = :author and c.client_comment_id = :client")
        .param("author", author.value())
        .param("client", clientCommentId)
        .query(CommentRepositoryImpl::comment)
        .optional();
  }

  @Override
  public List<Comment> findVisible(CommentVisibility visibility, Collection<UUID> ids) {
    var statement =
        jdbc.sql(
                SELECT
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
        SELECT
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
      statement = statement.param("at", at(after.createdAt())).param("last", after.id());
    }
    return CommentVisibilitySql.bind(statement, visibility)
        .query(CommentRepositoryImpl::comment)
        .list();
  }

  @Override
  public void edit(UUID id, String text, Instant at) {
    // Hai máy cùng lưu (lost update): người gọi đã khoá dòng bài rồi mới so version.
    jdbc.sql(
            "update post_comments set edited_at = case when body <> :body then :at else edited_at"
                + " end, body = :body, version = version + 1 where id = :id")
        .param("id", id)
        .param("body", text)
        .param("at", at(at))
        .update();
  }

  @Override
  public List<UUID> remove(Comment comment) {
    // Hai người cùng xoá (trừ hai lần): trừ đúng số dòng câu lệnh này xoá được, dưới khoá dòng bài.
    var ids =
        jdbc.sql(
                "delete from post_comments where id = :id"
                    + (comment.rootId() == null ? " or root_id = :id" : "")
                    + " returning id")
            .param("id", comment.id())
            .query(UUID.class)
            .list();
    addToPost(comment.postId(), -ids.size());
    if (comment.rootId() != null) {
      addToRoot(comment.rootId(), -ids.size());
    }
    return ids;
  }

  @Override
  public void deleteOfPost(UUID postId) {
    jdbc.sql("delete from post_comments where post_id = :post").param("post", postId).update();
  }

  @Override
  public void setCommenting(UUID postId, boolean open) {
    // Bình luận lọt vào sau khi đã tắt: người gửi và người tắt cùng xếp hàng ở khoá dòng bài.
    jdbc.sql("update posts set comments_open = :open where id = :id")
        .param("open", open)
        .param("id", postId)
        .update();
  }

  private void addToPost(UUID postId, int delta) {
    jdbc.sql("update posts set comment_count = comment_count + :delta where id = :id")
        .param("delta", delta)
        .param("id", postId)
        .update();
  }

  private void addToRoot(UUID rootId, int delta) {
    jdbc.sql("update post_comments set reply_count = reply_count + :delta where id = :id")
        .param("delta", delta)
        .param("id", rootId)
        .update();
  }

  private static Comment comment(ResultSet rs, int row) throws SQLException {
    var counts = new EnumMap<ReactionKind, Integer>(ReactionKind.class);
    for (var kind : ReactionKind.values()) {
      counts.put(kind, rs.getInt(kind.name().toLowerCase(Locale.ROOT) + "_count"));
    }
    var edited = rs.getObject("edited_at", OffsetDateTime.class);
    return new Comment(
        rs.getObject("id", UUID.class),
        rs.getObject("post_id", UUID.class),
        rs.getObject("root_id", UUID.class),
        new UserId(rs.getObject("author_id", UUID.class)),
        rs.getObject("client_comment_id", UUID.class),
        rs.getString("body"),
        rs.getLong("version"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        edited == null ? null : edited.toInstant(),
        rs.getInt("reply_count"),
        new ReactionCounts(counts));
  }

  private static OffsetDateTime at(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
