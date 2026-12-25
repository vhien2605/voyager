package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class CommentRepositoryImpl implements CommentRepository {
  /** Đọc dòng bằng {@link #comment}. */
  static final String SELECT = "select c.* from post_comments c";

  private final JdbcClient jdbc;

  @Override
  public void add(Comment comment) {
    // Hai lần gửi cùng mã, câu trả lời mồ côi: người gọi đã khoá dòng bài; unique (author_id,
    // client_comment_id) là lớp chặn cuối.
    jdbc.sql(
            "insert into post_comments (id, post_id, root_id, author_id, client_comment_id, body,"
                + " version, created_at)"
                + " values (:id, :post, :root::uuid, :author, :client, :body, :version, :created)")
        .param("id", comment.id().value())
        .param("post", comment.postId().value())
        .param("root", comment.rootId() == null ? null : comment.rootId().value().toString())
        .param("author", comment.authorId().value())
        .param("client", comment.clientCommentId())
        .param("body", comment.text())
        .param("version", comment.version())
        .param("created", at(comment.createdAt()))
        .update();
  }

  @Override
  public Optional<Comment> find(CommentId id) {
    return jdbc.sql(SELECT + " where c.id = :id")
        .param("id", id.value())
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
  public void save(Comment comment) {
    // Hai máy cùng lưu (lost update): người gọi đã khoá dòng bài rồi mới đọc và so version.
    jdbc.sql(
            "update post_comments set body = :body, version = :version, edited_at = :edited"
                + " where id = :id")
        .param("id", comment.id().value())
        .param("body", comment.text())
        .param("version", comment.version())
        .param(
            "edited",
            comment.editedAt() == null ? null : at(comment.editedAt()),
            Types.TIMESTAMP_WITH_TIMEZONE)
        .update();
  }

  @Override
  public void saveMentions(Comment comment, List<Mention> mentions) {
    // Hai lần ghi đè nhau: người gọi đã khoá dòng bài.
    MentionSql.replace(jdbc, comment.id().value(), comment.postId().value(), mentions);
  }

  @Override
  public List<Mention> mentionsOf(CommentId id) {
    return MentionSql.of(jdbc, List.of(id.value())).getOrDefault(id.value(), List.of());
  }

  @Override
  public void saveCounts(Comment comment) {
    // Cộng đè nhau (lost update): người gọi đã khoá dòng bài rồi mới đọc số.
    var reactions = comment.reactions();
    jdbc.sql(
            "update post_comments set reply_count = :replies, like_count = :like,"
                + " love_count = :love, haha_count = :haha, wow_count = :wow, sad_count = :sad,"
                + " angry_count = :angry, revision = :revision where id = :id")
        .param("id", comment.id().value())
        .param("replies", comment.replyCount())
        .param("like", reactions.of(ReactionKind.LIKE))
        .param("love", reactions.of(ReactionKind.LOVE))
        .param("haha", reactions.of(ReactionKind.HAHA))
        .param("wow", reactions.of(ReactionKind.WOW))
        .param("sad", reactions.of(ReactionKind.SAD))
        .param("angry", reactions.of(ReactionKind.ANGRY))
        .param("revision", comment.revision())
        .update();
  }

  @Override
  public List<CommentId> remove(Comment comment) {
    // Hai người cùng xoá (trừ hai lần): trừ đúng số dòng câu lệnh này xoá được, dưới khoá dòng bài.
    var ids =
        jdbc.sql(
                "delete from post_comments where id = :id"
                    + (comment.rootId() == null ? " or root_id = :id" : "")
                    + " returning id")
            .param("id", comment.id().value())
            .query(UUID.class)
            .list();
    MentionSql.removeOfSources(jdbc, ids);
    jdbc.sql("delete from reactions where target_id = any(:ids::uuid[])")
        .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new))
        .update();
    return ids.stream().map(CommentId::new).toList();
  }

  @Override
  public void deleteOfPost(PostId postId) {
    jdbc.sql("delete from post_comments where post_id = :post")
        .param("post", postId.value())
        .update();
  }

  /** Một dòng của {@code post_comments}. */
  static Comment comment(ResultSet rs, int row) throws SQLException {
    var counts = new EnumMap<ReactionKind, Integer>(ReactionKind.class);
    for (var kind : ReactionKind.values()) {
      counts.put(kind, rs.getInt(kind.name().toLowerCase(Locale.ROOT) + "_count"));
    }
    var edited = rs.getObject("edited_at", OffsetDateTime.class);
    var root = rs.getObject("root_id", UUID.class);
    return Comment.reconstitute(
        new CommentId(rs.getObject("id", UUID.class)),
        new PostId(rs.getObject("post_id", UUID.class)),
        root == null ? null : new CommentId(root),
        new UserId(rs.getObject("author_id", UUID.class)),
        rs.getObject("client_comment_id", UUID.class),
        rs.getString("body"),
        rs.getLong("version"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        edited == null ? null : edited.toInstant(),
        rs.getInt("reply_count"),
        new ReactionCounts(counts),
        rs.getLong("revision"));
  }

  private static OffsetDateTime at(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
