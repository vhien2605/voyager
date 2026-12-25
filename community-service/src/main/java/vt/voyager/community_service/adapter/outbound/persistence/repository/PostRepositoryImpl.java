package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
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
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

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
                + " haha_count, wow_count, sad_count, angry_count, comment_count, share_count)"
                + " values (:id, :author, :client, :body, :visibility, :shared, :open, :broken,"
                + " :version, :created, :edited, :like, :love, :haha, :wow, :sad, :angry,"
                + " :comments, :shares)")
        .param("id", post.id())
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
  public void update(Post post) {
    jdbc.sql(
            "update posts set body = :body, visibility = :visibility, version = :version,"
                + " edited_at = :edited where id = :id")
        .param("body", post.text())
        .param("visibility", post.visibility().name())
        .param("version", post.version())
        .param("edited", at(post.editedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
        .param("id", post.id())
        .update();
  }

  @Override
  public void setShareCount(UUID id, int count) {
    jdbc.sql("update posts set share_count = :count where id = :id")
        .param("count", count)
        .param("id", id)
        .update();
  }

  @Override
  public void remove(UUID id) {
    jdbc.sql("delete from posts where id = :id").param("id", id).update();
  }

  @Override
  public List<Instant> sendsSince(UserId author, Instant after) {
    return jdbc.sql(
            "select sent_at from post_sends where author_id = :author and sent_at > :after")
        .param("author", author.value())
        .param("after", at(after))
        .query((rs, row) -> rs.getObject("sent_at", OffsetDateTime.class).toInstant())
        .list();
  }

  @Override
  public void addSend(UserId author, Instant at) {
    jdbc.sql("insert into post_sends (author_id, sent_at) values (:author, :at)")
        .param("author", author.value())
        .param("at", at(at))
        .update();
  }

  @Override
  public void removeSendsBefore(Instant before) {
    jdbc.sql("delete from post_sends where sent_at < :before").param("before", at(before)).update();
  }

  @Override
  public Optional<Post> find(UUID id) {
    return jdbc.sql(SELECT + " where p.id = :id")
        .param("id", id)
        .query(PostRepositoryImpl::post)
        .optional();
  }

  @Override
  public List<Post> findVisible(Viewer viewer, Collection<UUID> ids) {
    var statement =
        jdbc.sql(
                SELECT
                    + " where p.id = any(:ids::uuid[]) and "
                    + PostVisibilitySql.VISIBLE
                    + " order by p.created_at desc, p.id desc")
            .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new));
    return PostVisibilitySql.bind(statement, viewer).query(PostRepositoryImpl::post).list();
  }

  @Override
  public Optional<Post> lock(UUID id) {
    // Mọi thao tác ghi lên một bài xếp hàng ở đây (ADR-004); chờ quá 2 giây thì 409.
    return jdbc.sql(SELECT + " where p.id = :id for update")
        .param("id", id)
        .query(PostRepositoryImpl::post)
        .optional();
  }

  @Override
  public void lockAuthor(UserId author) {
    // Đăng song song đều thấy còn lượt (write skew): khoá tư vấn theo người, nhả khi giao dịch xong.
    // Chưa có dòng nào để khoá, và Spring không có sẵn loại khoá này của PostgreSQL.
    jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
        .param("key", "post:" + author.value())
        .query()
        .singleRow();
  }

  /** Một dòng của {@code posts}; các lớp đọc danh sách dùng chung. */
  static Post post(ResultSet rs, int row) throws SQLException {
    var counts = new EnumMap<ReactionKind, Integer>(ReactionKind.class);
    for (var kind : ReactionKind.values()) {
      counts.put(kind, rs.getInt(kind.name().toLowerCase(Locale.ROOT) + "_count"));
    }
    var edited = rs.getObject("edited_at", OffsetDateTime.class);
    return new Post(
        rs.getObject("id", UUID.class),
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
        rs.getInt("share_count"));
  }

  private static OffsetDateTime at(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
