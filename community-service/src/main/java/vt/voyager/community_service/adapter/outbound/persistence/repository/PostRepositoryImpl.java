package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.util.List;
import vt.voyager.community_service.domain.value.Hashtags;
import vt.voyager.community_service.domain.value.Mention;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class PostRepositoryImpl implements PostRepository {
  /** Đọc dòng bằng {@link #post}. */
  static final String SELECT = "select p.* from posts p";

  private final JdbcClient jdbc;

  @Override
  public void add(Post post) {
    var reactions = post.reactions();
    jdbc.sql(
            "insert into posts (id, author_id, client_post_id, body, visibility, shared_post_id,"
                + " comments_open, broken, version, created_at, edited_at, like_count, love_count,"
                + " haha_count, wow_count, sad_count, angry_count, comment_count, share_count, revision,"
                + " published, index_version)"
                + " values (:id, :author, :client, :body, :visibility, :shared, :open, :broken,"
                + " :version, :created, :edited, :like, :love, :haha, :wow, :sad, :angry,"
                + " :comments, :shares, :revision, :published, :indexVersion)")
        .param("published", post.published())
        .param("indexVersion", post.indexVersion())
        .param("id", post.id().value())
        .param("author", post.authorId().value())
        .param("client", post.clientPostId())
        .param("body", post.text())
        .param("visibility", post.visibility().name())
        .param("shared", post.sharedPostId(), Types.OTHER)
        .param("open", post.commentsOpen())
        .param("broken", post.broken())
        .param("version", post.version())
        .param("created", at(post.createdAt()))
        .param("edited", at(post.editedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
        .param("like", reactions.of(ReactionKind.LIKE))
        .param("love", reactions.of(ReactionKind.LOVE))
        .param("haha", reactions.of(ReactionKind.HAHA))
        .param("wow", reactions.of(ReactionKind.WOW))
        .param("sad", reactions.of(ReactionKind.SAD))
        .param("angry", reactions.of(ReactionKind.ANGRY))
        .param("comments", post.commentCount())
        .param("shares", post.shareCount())
        .param("revision", post.revision())
        .update();
  }

  @Override
  public Optional<Post> findByClient(UserId author, UUID clientPostId) {
    return jdbc.sql(SELECT + " where p.author_id = :author and p.client_post_id = :client")
        .param("author", author.value())
        .param("client", clientPostId)
        .query(PostRepositoryImpl::post)
        .optional();
  }

  @Override
  public void save(Post post) {
    // Lost update: người gọi đã khoá dòng bằng lock() rồi mới đọc và đổi.
    jdbc.sql(
            "update posts set body = :body, visibility = :visibility, comments_open = :open,"
                + " broken = :broken, version = :version, edited_at = :edited, created_at = :created,"
                + " published = :published, index_version = :indexVersion where id = :id")
        .param("created", at(post.createdAt()))
        .param("published", post.published())
        .param("indexVersion", post.indexVersion())
        .param("body", post.text())
        .param("visibility", post.visibility().name())
        .param("open", post.commentsOpen())
        .param("broken", post.broken())
        .param("version", post.version())
        .param("edited", at(post.editedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
        .param("id", post.id().value())
        .update();
  }

  @Override
  public void saveCounts(Post post) {
    // Lost update: như save(), đếm trên dòng đã khoá.
    var reactions = post.reactions();
    jdbc.sql(
            "update posts set like_count = :like, love_count = :love, haha_count = :haha,"
                + " wow_count = :wow, sad_count = :sad, angry_count = :angry,"
                + " comment_count = :comments, share_count = :shares, revision = :revision"
                + " where id = :id")
        .param("like", reactions.of(ReactionKind.LIKE))
        .param("love", reactions.of(ReactionKind.LOVE))
        .param("haha", reactions.of(ReactionKind.HAHA))
        .param("wow", reactions.of(ReactionKind.WOW))
        .param("sad", reactions.of(ReactionKind.SAD))
        .param("angry", reactions.of(ReactionKind.ANGRY))
        .param("comments", post.commentCount())
        .param("shares", post.shareCount())
        .param("revision", post.revision())
        .param("id", post.id().value())
        .update();
  }

  @Override
  public void saveMarks(Post post, List<Mention> mentions) {
    // Người gọi đã khoá người đăng (bài mới) hoặc dòng bài (sửa, sau khi so version), nên hai lần
    // lưu không trộn thẻ và người được nhắc của nhau (lost update), xoá cùng lúc không để lại dòng
    // mồ côi. Khoá chính của hai bảng là lớp chặn cuối.
    var id = post.id().value();
    HashtagSql.replace(jdbc, id, post.createdAt(), Hashtags.of(post.text()));
    MentionSql.replace(jdbc, id, id, mentions);
  }

  @Override
  public List<Mention> mentionsOf(PostId id) {
    return MentionSql.of(jdbc, List.of(id.value())).getOrDefault(id.value(), List.of());
  }

  @Override
  public void remove(PostId id) {
    HashtagSql.removeOfPost(jdbc, id.value());
    MentionSql.removeOfPost(jdbc, id.value());
    jdbc.sql("delete from posts where id = :id").param("id", id.value()).update();
  }

  @Override
  public Optional<Post> find(PostId id) {
    return jdbc.sql(SELECT + " where p.id = :id")
        .param("id", id.value())
        .query(PostRepositoryImpl::post)
        .optional();
  }

  @Override
  public Optional<Post> lock(PostId id) {
    // Mọi thao tác ghi lên một bài xếp hàng ở đây (ADR-004); chờ quá 2 giây thì 409.
    return jdbc.sql(SELECT + " where p.id = :id for update")
        .param("id", id.value())
        .query(PostRepositoryImpl::post)
        .optional();
  }

  /** Một dòng của {@code posts}; các lớp đọc danh sách dùng chung. */
  static Post post(ResultSet rs, int row) throws SQLException {
    var counts = new EnumMap<ReactionKind, Integer>(ReactionKind.class);
    for (var kind : ReactionKind.values()) {
      counts.put(kind, rs.getInt(kind.name().toLowerCase(Locale.ROOT) + "_count"));
    }
    var edited = rs.getObject("edited_at", OffsetDateTime.class);
    return Post.reconstitute(
        new PostId(rs.getObject("id", UUID.class)),
        new UserId(rs.getObject("author_id", UUID.class)),
        rs.getObject("client_post_id", UUID.class),
        rs.getString("body"),
        PostVisibility.valueOf(rs.getString("visibility")),
        rs.getObject("shared_post_id", UUID.class),
        rs.getBoolean("comments_open"),
        rs.getBoolean("broken"),
        rs.getLong("version"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        edited == null ? null : edited.toInstant(),
        new ReactionCounts(counts),
        rs.getInt("comment_count"),
        rs.getInt("share_count"),
        rs.getLong("revision"),
        rs.getBoolean("published"),
        rs.getLong("index_version"));
  }

  private static OffsetDateTime at(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
