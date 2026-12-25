package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.repository.AttachmentRepository;
import vt.voyager.community_service.domain.value.Attachment;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.GalleryItem;
import vt.voyager.community_service.domain.value.GalleryWindow;
import vt.voyager.community_service.domain.value.MessageRef;
import vt.voyager.community_service.domain.value.StoredUpload;
import vt.voyager.community_service.domain.value.Upload;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class AttachmentRepositoryImpl implements AttachmentRepository {
  private static final String SENDABLE =
      " owner_id = :owner and conversation_id = :conversation and status = 'UPLOADING'"
          + " and created_at > :since";

  private final JdbcClient jdbc;

  /** Đọc các cột của một file, dùng chung cho mọi câu đọc. */
  static Attachment attachment(ResultSet rs) throws SQLException {
    var error = rs.getString("error_code");
    return new Attachment(
        rs.getObject("file_id", UUID.class),
        AttachmentKind.valueOf(rs.getString("file_kind")),
        AttachmentStatus.valueOf(rs.getString("file_status")),
        rs.getObject("asset_id", UUID.class),
        rs.getObject("width", Integer.class),
        rs.getObject("height", Integer.class),
        rs.getObject("duration_ms", Integer.class),
        error == null ? null : AttachmentError.valueOf(error));
  }

  @Override
  public void add(
      UUID conversation,
      UserId owner,
      AttachmentKind kind,
      List<Upload> uploads,
      Instant now) {
    jdbc.sql(
            "insert into message_attachments"
                + " (id, conversation_id, owner_id, kind, status, object_key, created_at)"
                + " select t.id, :conversation, :owner, :kind, 'UPLOADING', t.key, :now"
                + " from unnest(:ids::uuid[], :keys::text[]) as t(id, key)")
        .param("conversation", conversation)
        .param("owner", owner.value())
        .param("kind", kind.name())
        .param("now", at(now))
        .param("ids", array(uploads, it -> it.attachmentId().toString()))
        .param("keys", array(uploads, Upload::objectKey))
        .update();
  }

  @Override
  public List<StoredUpload> sendable(
      UUID conversation, UserId owner, List<UUID> ids, Instant askedAfter) {
    return jdbc.sql(
            "select id as attachment_id, kind, object_key from message_attachments"
                + " where id = any(:ids::uuid[]) and"
                + SENDABLE)
        .param("ids", array(ids, UUID::toString))
        .param("conversation", conversation)
        .param("owner", owner.value())
        .param("since", at(askedAfter))
        .query(StoredUpload.class)
        .list();
  }

  @Override
  public List<StoredUpload> attach(
      UUID conversation,
      UserId owner,
      List<UUID> ids,
      long seq,
      Instant askedAfter,
      Instant now) {
    var attached =
        jdbc.sql(
                "update message_attachments a set seq = :seq, position = t.position,"
                    + " status = 'PROCESSING', processing_started_at = :now"
                    + " from unnest(:ids::uuid[]) with ordinality as t(file, position)"
                    + " where a.id = t.file and"
                    + SENDABLE
                    + " returning a.id as attachment_id, a.kind, a.object_key")
            .param("seq", seq)
            .param("now", at(now))
            .param("ids", array(ids, UUID::toString))
            .param("conversation", conversation)
            .param("owner", owner.value())
            .param("since", at(askedAfter))
            .query(StoredUpload.class)
            .list();
    // RETURNING không hứa thứ tự: xếp lại như người gửi đã chọn.
    return ids.stream()
        .flatMap(id -> attached.stream().filter(it -> it.attachmentId().equals(id)))
        .toList();
  }

  @Override
  public List<UUID> removeOf(UUID conversation, long seq) {
    return jdbc
        .sql(
            "delete from message_attachments where conversation_id = :conversation and seq = :seq"
                + " returning asset_id")
        .param("conversation", conversation)
        .param("seq", seq)
        .query((rs, row) -> Optional.ofNullable(rs.getObject("asset_id", UUID.class)))
        .list()
        .stream()
        .flatMap(Optional::stream)
        .toList();
  }

  @Override
  public List<UUID> removeAll(UUID conversation) {
    // Hai nửa dùng hai chỉ mục một phần: file đã gửi theo cuộc trò chuyện, file còn dở dang theo
    // trạng thái (chưa gửi thì chưa có seq).
    return jdbc
        .sql(
            "delete from message_attachments"
                + " where (conversation_id = :conversation and seq is not null)"
                + " or (conversation_id = :conversation and status = 'UPLOADING')"
                + " returning asset_id")
        .param("conversation", conversation)
        .query((rs, row) -> Optional.ofNullable(rs.getObject("asset_id", UUID.class)))
        .list()
        .stream()
        .flatMap(Optional::stream)
        .toList();
  }

  @Override
  public boolean firstTime(UUID eventId) {
    return jdbc.sql(
                "insert into inbox_messages (event_id) values (:id) on conflict do nothing")
            .param("id", eventId)
            .update()
        > 0;
  }

  @Override
  public Optional<MessageRef> complete(
      UUID id, UUID assetId, Integer width, Integer height, Integer durationMs) {
    return jdbc.sql(
            "update message_attachments set status = 'READY', asset_id = :asset, width = :width,"
                + " height = :height, duration_ms = :duration"
                + " where id = :id and status = 'PROCESSING'"
                + " returning conversation_id, seq")
        .param("id", id)
        .param("asset", assetId)
        .param("width", width, java.sql.Types.INTEGER)
        .param("height", height, java.sql.Types.INTEGER)
        .param("duration", durationMs, java.sql.Types.INTEGER)
        .query(MessageRef.class)
        .optional();
  }

  @Override
  public Optional<MessageRef> fail(UUID id, AttachmentError error) {
    return jdbc.sql(
            "update message_attachments set status = 'FAILED', error_code = :error"
                + " where id = :id and status = 'PROCESSING' returning conversation_id, seq")
        .param("id", id)
        .param("error", error.name())
        .query(MessageRef.class)
        .optional();
  }

  @Override
  public Optional<UUID> assetOf(UUID id) {
    return jdbc.sql("select asset_id from message_attachments where id = :id")
        .param("id", id)
        .query((rs, row) -> Optional.ofNullable(rs.getObject("asset_id", UUID.class)))
        .optional()
        .flatMap(Function.identity());
  }

  @Override
  public int removeAbandoned(Instant askedBefore, int limit) {
    return jdbc.sql(
            "delete from message_attachments where id in (select id from message_attachments"
                + " where status = 'UPLOADING' and created_at < :before"
                + " limit :limit for update skip locked)")
        .param("before", at(askedBefore))
        .param("limit", limit)
        .update();
  }

  @Override
  public List<MessageRef> failStuck(Instant startedBefore, int limit) {
    // Job và kết quả cùng lúc (hai kết cục cho một file): một UPDATE, điều kiện trạng thái được xét
    // khi đã khoá dòng; dòng đang bị giữ thì bỏ qua. created_at chỉ để dùng được chỉ mục.
    return jdbc.sql(
            "update message_attachments set status = 'FAILED', error_code = 'PROCESSING_FAILED'"
                + " where id in (select id from message_attachments"
                + " where status = 'PROCESSING' and created_at < :before"
                + " and processing_started_at < :before"
                + " limit :limit for update skip locked)"
                + " returning conversation_id, seq")
        .param("before", at(startedBefore))
        .param("limit", limit)
        .query(MessageRef.class)
        .list();
  }

  @Override
  public List<GalleryItem> gallery(UUID conversation, GalleryWindow window, int limit) {
    var after = window.after();
    var query =
        jdbc.sql(
                "select seq, position, id as file_id, kind as file_kind, status as file_status,"
                    + " asset_id, width, height, duration_ms, error_code"
                    + " from message_attachments where conversation_id = :conversation"
                    + " and seq is not null and status = 'READY'"
                    + (after == null ? "" : " and (seq, position) < (:seq, :position)")
                    + " order by seq desc, position desc limit :limit")
            .param("conversation", conversation)
            .param("limit", limit);
    if (after != null) {
      query = query.param("seq", after.seq()).param("position", after.position());
    }
    return query
        .query(
            (rs, row) ->
                new GalleryItem(rs.getLong("seq"), rs.getInt("position"), attachment(rs)))
        .list();
  }

  private static OffsetDateTime at(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }

  private static <T> String[] array(List<T> items, Function<T, String> text) {
    return items.stream().map(text).toArray(String[]::new);
  }
}
