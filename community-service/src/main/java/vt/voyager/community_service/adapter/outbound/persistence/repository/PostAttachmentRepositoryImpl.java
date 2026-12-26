package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.PostAttachment;
import vt.voyager.community_service.domain.repository.PostAttachmentRepository;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.FilePlace;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class PostAttachmentRepositoryImpl implements PostAttachmentRepository {
  private static final String SELECT =
      "select id, owner_id, kind, object_key, status, created_at, post_id, comment_id, position,"
          + " processing_started_at, asset_id, width, height, duration_ms, error_code, draft"
          + " from post_attachments";
  private static final String OF_OWNER = " where id = any(:ids::uuid[]) and owner_id = :owner";

  private final JdbcClient jdbc;

  @Override
  public boolean firstTime(UUID eventId) {
    // Event kết quả giao lặp: khoá chính của inbox chặn lần hai.
    return jdbc.sql(
                "insert into inbox_messages (event_id) values (:id) on conflict do nothing")
            .param("id", eventId)
            .update()
        > 0;
  }

  @Override
  public void add(List<PostAttachment> files) {
    // Các file của một yêu cầu cùng người và giờ xin; loại thì mỗi file một khác.
    var first = files.getFirst();
    jdbc.sql(
            "insert into post_attachments (id, owner_id, kind, status, object_key, created_at)"
                + " select t.id, :owner, t.kind, 'UPLOADING', t.key, :now"
                + " from unnest(:ids::uuid[], :kinds::text[], :keys::text[]) as t(id, kind, key)")
        .param("owner", first.owner().value())
        .param("now", at(first.requestedAt()))
        .param("ids", array(files, it -> it.id().value().toString()))
        .param("kinds", array(files, it -> it.kind().name()))
        .param("keys", array(files, PostAttachment::objectKey))
        .update();
  }

  @Override
  public Optional<PostAttachment> find(AttachmentId id) {
    return one(SELECT + " where id = :id", id);
  }

  @Override
  public List<PostAttachment> find(UserId owner, List<AttachmentId> ids) {
    return ofOwner(SELECT + OF_OWNER, owner, ids);
  }

  @Override
  public List<PostAttachment> lock(UserId owner, List<AttachmentId> ids) {
    // Hai bài cùng lấy một file: khoá theo thứ tự id để không chờ vòng nhau.
    return ofOwner(SELECT + OF_OWNER + " order by id for update", owner, ids);
  }

  @Override
  public Optional<PostAttachment> lock(AttachmentId id) {
    return one(SELECT + " where id = :id for update", id);
  }

  @Override
  public List<PostAttachment> lock(FilePlace place) {
    return jdbc.sql(
            SELECT
                + " where post_id = :post and comment_id is not distinct from :comment::uuid"
                + " order by position for update")
        .param("post", place.post().value())
        .param("comment", text(place.comment()))
        .query(PostAttachmentRepositoryImpl::file)
        .list();
  }

  @Override
  public List<PostId> lockStuckPosts(Instant startedBefore, int limit) {
    // Job và người sửa bài cùng lúc: khoá dòng bài trước rồi mới tới dòng file, bài đang bị giữ thì
    // bỏ qua. created_at chỉ để dùng được chỉ mục.
    return jdbc.sql(
            "select id from posts where id in (select post_id from post_attachments"
                + " where status = 'PROCESSING' and created_at < :before"
                + " and processing_started_at < :before)"
                + " limit :limit for update skip locked")
        .param("before", at(startedBefore))
        .param("limit", limit)
        .query((rs, row) -> new PostId(rs.getObject("id", UUID.class)))
        .list();
  }

  @Override
  public List<PostAttachment> lockStuck(List<PostId> posts, Instant startedBefore) {
    return jdbc.sql(
            SELECT
                + " where post_id = any(:ids::uuid[]) and status = 'PROCESSING'"
                + " and processing_started_at < :before for update")
        .param("ids", array(posts, it -> it.value().toString()))
        .param("before", at(startedBefore))
        .query(PostAttachmentRepositoryImpl::file)
        .list();
  }

  private Optional<PostAttachment> one(String sql, AttachmentId id) {
    return jdbc.sql(sql)
        .param("id", id.value())
        .query(PostAttachmentRepositoryImpl::file)
        .optional();
  }

  private List<PostAttachment> ofOwner(String sql, UserId owner, List<AttachmentId> ids) {
    return jdbc.sql(sql)
        .param("ids", array(ids, it -> it.value().toString()))
        .param("owner", owner.value())
        .query(PostAttachmentRepositoryImpl::file)
        .list();
  }

  private static PostAttachment file(ResultSet rs, int row) throws SQLException {
    var post = rs.getObject("post_id", UUID.class);
    var comment = rs.getObject("comment_id", UUID.class);
    var started = rs.getObject("processing_started_at", OffsetDateTime.class);
    var asset = rs.getObject("asset_id", UUID.class);
    var error = rs.getString("error_code");
    return PostAttachment.reconstitute(
        new AttachmentId(rs.getObject("id", UUID.class)),
        new UserId(rs.getObject("owner_id", UUID.class)),
        AttachmentKind.valueOf(rs.getString("kind")),
        rs.getString("object_key"),
        AttachmentStatus.valueOf(rs.getString("status")),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        post == null
            ? null
            : new FilePlace(new PostId(post), comment == null ? null : new CommentId(comment)),
        rs.getObject("position", Integer.class),
        started == null ? null : started.toInstant(),
        asset == null
            ? null
            : new ProcessedFile(
                asset,
                rs.getObject("width", Integer.class),
                rs.getObject("height", Integer.class),
                rs.getObject("duration_ms", Integer.class)),
        error == null ? null : AttachmentError.valueOf(error),
        rs.getBoolean("draft"));
  }

  @Override
  public void save(List<PostAttachment> files) {
    // Hai kết cục cho một file (lost update): người gọi đã khoá các dòng này trước khi đổi.
    jdbc.sql(
            "update post_attachments a set status = t.status, post_id = t.post,"
                + " comment_id = t.comment, position = t.position,"
                + " processing_started_at = t.started, asset_id = t.asset, width = t.width,"
                + " height = t.height, duration_ms = t.duration, error_code = t.error, draft = t.draft"
                + " from unnest(:ids::uuid[], :statuses::text[], :posts::uuid[],"
                + " :comments::uuid[], :positions::int[], :started::timestamptz[],"
                + " :assets::uuid[], :widths::int[], :heights::int[], :durations::int[],"
                + " :errors::text[], :drafts::boolean[]) as t(id, status, post, comment, position,"
                + " started, asset, width, height, duration, error, draft) where a.id = t.id")
        .param("drafts", files.stream().map(PostAttachment::draft).toArray(Boolean[]::new))
        .param("ids", array(files, it -> it.id().value().toString()))
        .param("statuses", array(files, it -> it.status().name()))
        .param(
            "posts",
            array(files, it -> it.place() == null ? null : it.place().post().value().toString()))
        .param(
            "comments", array(files, it -> it.place() == null ? null : text(it.place().comment())))
        .param("positions", files.stream().map(PostAttachment::position).toArray(Integer[]::new))
        .param(
            "started", array(files, it -> Objects.toString(it.processingStartedAt(), null)))
        .param(
            "assets",
            array(
                files, it -> it.result() == null ? null : it.result().assetId().toString()))
        .param("widths", numbers(files, ProcessedFile::width))
        .param("heights", numbers(files, ProcessedFile::height))
        .param("durations", numbers(files, ProcessedFile::durationMs))
        .param("errors", array(files, it -> it.error() == null ? null : it.error().name()))
        .update();
  }

  @Override
  public List<UUID> remove(List<AttachmentId> ids) {
    return assets(
        jdbc.sql(
                "delete from post_attachments where id = any(:ids::uuid[]) returning asset_id")
            .param("ids", array(ids, it -> it.value().toString())));
  }

  @Override
  public List<UUID> removeAllOfPost(PostId post) {
    return assets(
        jdbc.sql("delete from post_attachments where post_id = :post returning asset_id")
            .param("post", post.value()));
  }

  @Override
  public List<UUID> removeAllOfComments(PostId post, List<CommentId> comments) {
    return jdbc.sql(
            "delete from post_attachments where post_id = :post"
                + " and comment_id = any(:comments::uuid[]) returning asset_id")
        .param("post", post.value())
        .param(
            "comments", comments.stream().map(it -> it.value().toString()).toArray(String[]::new))
        .query((rs, row) -> rs.getObject("asset_id", UUID.class))
        .list()
        .stream()
        .filter(Objects::nonNull)
        .toList();
  }

  @Override
  public int removeAbandoned(Instant askedBefore, int limit) {
    return jdbc.sql(
            "delete from post_attachments where id in (select id from post_attachments"
                + " where status = 'UPLOADING' and created_at < :before"
                + " limit :limit for update skip locked)")
        .param("before", at(askedBefore))
        .param("limit", limit)
        .update();
  }

  private static List<UUID> assets(JdbcClient.StatementSpec delete) {
    return delete
        .query((rs, row) -> Optional.ofNullable(rs.getObject("asset_id", UUID.class)))
        .list()
        .stream()
        .flatMap(Optional::stream)
        .toList();
  }

  private static String text(CommentId comment) {
    return comment == null ? null : comment.value().toString();
  }

  private static Integer[] numbers(
      List<PostAttachment> files, Function<ProcessedFile, Integer> value) {
    return files.stream()
        .map(it -> it.result() == null ? null : value.apply(it.result()))
        .toArray(Integer[]::new);
  }

  private static OffsetDateTime at(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }

  private static <T> String[] array(List<T> items, Function<T, String> text) {
    return items.stream().map(text).toArray(String[]::new);
  }
}
