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
import vt.voyager.community_service.domain.aggregate.Attachment;
import vt.voyager.community_service.domain.repository.AttachmentRepository;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.MessageId;
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class AttachmentRepositoryImpl implements AttachmentRepository {
  private static final String SELECT =
      "select id, conversation_id, owner_id, kind, object_key, status, created_at, seq, position,"
          + " processing_started_at, asset_id, width, height, duration_ms, error_code"
          + " from message_attachments";
  private static final String OF_OWNER = " where id = any(:ids::uuid[]) and owner_id = :owner";

  private final JdbcClient jdbc;

  @Override
  public void add(List<Attachment> files) {
    // Các file của một yêu cầu cùng cuộc trò chuyện, người, loại và giờ xin.
    var first = files.getFirst();
    jdbc.sql(
            "insert into message_attachments"
                + " (id, conversation_id, owner_id, kind, status, object_key, created_at)"
                + " select t.id, :conversation, :owner, :kind, 'UPLOADING', t.key, :now"
                + " from unnest(:ids::uuid[], :keys::text[]) as t(id, key)")
        .param("conversation", first.conversation().value())
        .param("owner", first.owner().value())
        .param("kind", first.kind().name())
        .param("now", at(first.requestedAt()))
        .param("ids", array(files, it -> it.id().value().toString()))
        .param("keys", array(files, Attachment::objectKey))
        .update();
  }

  @Override
  public List<Attachment> find(UserId owner, List<AttachmentId> ids) {
    return ofOwner(SELECT + OF_OWNER, owner, ids);
  }

  @Override
  public List<Attachment> lock(UserId owner, List<AttachmentId> ids) {
    // Khoá theo thứ tự id để hai giao dịch không chờ vòng nhau.
    return ofOwner(SELECT + OF_OWNER + " order by id for update", owner, ids);
  }

  private List<Attachment> ofOwner(String sql, UserId owner, List<AttachmentId> ids) {
    return jdbc.sql(sql)
        .param("ids", array(ids, it -> it.value().toString()))
        .param("owner", owner.value())
        .query(AttachmentRepositoryImpl::attachment)
        .list();
  }

  @Override
  public Optional<Attachment> lock(AttachmentId id) {
    return jdbc.sql(SELECT + " where id = :id for update")
        .param("id", id.value())
        .query(AttachmentRepositoryImpl::attachment)
        .optional();
  }

  @Override
  public List<Attachment> lockStuck(Instant startedBefore, int limit) {
    // Job và kết quả cùng lúc: khoá dòng, dòng đang bị giữ thì bỏ qua. created_at chỉ để dùng được
    // chỉ mục.
    return jdbc.sql(
            SELECT
                + " where status = 'PROCESSING' and created_at < :before"
                + " and processing_started_at < :before"
                + " limit :limit for update skip locked")
        .param("before", at(startedBefore))
        .param("limit", limit)
        .query(AttachmentRepositoryImpl::attachment)
        .list();
  }

  private static Attachment attachment(ResultSet rs, int row) throws SQLException {
    var conversation = new ConversationId(rs.getObject("conversation_id", UUID.class));
    var seq = rs.getObject("seq", Long.class);
    var started = rs.getObject("processing_started_at", OffsetDateTime.class);
    var asset = rs.getObject("asset_id", UUID.class);
    var error = rs.getString("error_code");
    return Attachment.reconstitute(
        new AttachmentId(rs.getObject("id", UUID.class)),
        conversation,
        new UserId(rs.getObject("owner_id", UUID.class)),
        AttachmentKind.valueOf(rs.getString("kind")),
        rs.getString("object_key"),
        AttachmentStatus.valueOf(rs.getString("status")),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        seq == null ? null : new MessageId(conversation, seq),
        rs.getObject("position", Integer.class),
        started == null ? null : started.toInstant(),
        asset == null
            ? null
            : new ProcessedFile(
                asset,
                rs.getObject("width", Integer.class),
                rs.getObject("height", Integer.class),
                rs.getObject("duration_ms", Integer.class)),
        error == null ? null : AttachmentError.valueOf(error));
  }

  @Override
  public void save(List<Attachment> files) {
    // Hai kết cục cho một file (lost update): người gọi đã khoá các dòng này trước khi đổi.
    jdbc.sql(
            "update message_attachments a set status = t.status, seq = t.seq,"
                + " position = t.position, processing_started_at = t.started, asset_id = t.asset,"
                + " width = t.width, height = t.height, duration_ms = t.duration,"
                + " error_code = t.error"
                + " from unnest(:ids::uuid[], :statuses::text[], :seqs::bigint[],"
                + " :positions::int[], :started::timestamptz[], :assets::uuid[], :widths::int[],"
                + " :heights::int[], :durations::int[], :errors::text[])"
                + " as t(id, status, seq, position, started, asset, width, height, duration, error)"
                + " where a.id = t.id")
        .param("ids", array(files, it -> it.id().value().toString()))
        .param("statuses", array(files, it -> it.status().name()))
        .param(
            "seqs",
            files.stream()
                .map(it -> it.message() == null ? null : it.message().seq())
                .toArray(Long[]::new))
        .param("positions", files.stream().map(Attachment::position).toArray(Integer[]::new))
        .param(
            "started",
            array(files, it -> Objects.toString(it.processingStartedAt(), null)))
        .param(
            "assets",
            array(
                files,
                it -> it.result() == null ? null : it.result().assetId().toString()))
        .param("widths", numbers(files, ProcessedFile::width))
        .param("heights", numbers(files, ProcessedFile::height))
        .param("durations", numbers(files, ProcessedFile::durationMs))
        .param("errors", array(files, it -> it.error() == null ? null : it.error().name()))
        .update();
  }

  private static Integer[] numbers(
      List<Attachment> files, Function<ProcessedFile, Integer> value) {
    return files.stream()
        .map(it -> it.result() == null ? null : value.apply(it.result()))
        .toArray(Integer[]::new);
  }

  @Override
  public List<UUID> removeOf(MessageId message) {
    return jdbc
        .sql(
            "delete from message_attachments where conversation_id = :conversation and seq = :seq"
                + " returning asset_id")
        .param("conversation", message.conversation().value())
        .param("seq", message.seq())
        .query((rs, row) -> Optional.ofNullable(rs.getObject("asset_id", UUID.class)))
        .list()
        .stream()
        .flatMap(Optional::stream)
        .toList();
  }

  @Override
  public List<UUID> removeAll(ConversationId conversation) {
    // Hai nửa dùng hai chỉ mục một phần: file đã gửi theo cuộc trò chuyện, file còn dở dang theo
    // trạng thái (chưa gửi thì chưa có seq).
    return jdbc
        .sql(
            "delete from message_attachments"
                + " where (conversation_id = :conversation and seq is not null)"
                + " or (conversation_id = :conversation and status = 'UPLOADING')"
                + " returning asset_id")
        .param("conversation", conversation.value())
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
  public int removeAbandoned(Instant askedBefore, int limit) {
    return jdbc.sql(
            "delete from message_attachments where id in (select id from message_attachments"
                + " where status = 'UPLOADING' and created_at < :before"
                + " limit :limit for update skip locked)")
        .param("before", at(askedBefore))
        .param("limit", limit)
        .update();
  }

  private static OffsetDateTime at(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }

  private static <T> String[] array(List<T> items, Function<T, String> text) {
    return items.stream().map(text).toArray(String[]::new);
  }
}
