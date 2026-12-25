package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.repository.MessageRepository;
import vt.voyager.community_service.domain.value.Attachment;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.Message;
import vt.voyager.community_service.domain.value.MessageKind;
import vt.voyager.community_service.domain.value.MessageWindow;
import vt.voyager.community_service.domain.value.Quote;
import vt.voyager.community_service.domain.value.SystemAction;
import vt.voyager.community_service.domain.value.SystemLine;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class MessageRepositoryImpl implements MessageRepository {
  // Trích dẫn đọc từ tin gốc theo khoá chính trong cùng câu lệnh, nên luôn khớp với tin gốc. Đây là
  // chỗ duy nhất cắt chữ trích dẫn; left() của PostgreSQL đếm theo điểm mã.
  private static final String SELECT =
      "select m.seq, m.sender_id, m.client_message_id, m.kind, m.sent_at, m.shared_post_id,"
          + " q.shared_post_id is not null as quote_post,"
          // Body của System line là tên nhóm, không phải chữ của tin.
          + " case when m.kind = 'SYSTEM' then '' else m.body end as body,"
          + " case when m.kind = 'SYSTEM' then nullif(m.body, '') end as system_name,"
          + " m.action, m.subjects, m.new_admin,"
          + " m.recalled_at is not null as recalled, q.seq as quote_seq,"
          + " q.sender_id as quote_sender_id, left(q.body, "
          + Quote.MAX_CHARS
          + ") as quote_body, q.recalled_at is not null as quote_recalled,"
          + " (select f.kind from message_attachments f"
          + " where f.conversation_id = q.conversation_id and f.seq = q.seq"
          + " order by f.position limit 1) as quote_attachment"
          + " from messages m left join messages q"
          + " on q.conversation_id = m.conversation_id and q.seq = m.reply_to_seq"
          + " where m.conversation_id = :conversation";

  /**
   * Tin, trích dẫn và file trong một câu lệnh: đọc đúng lúc thu hồi không thấy chữ mà thiếu ảnh hay
   * ngược lại. Mỗi file một dòng; {@code messages} đã giới hạn số tin.
   */
  private static String withFiles(String messages) {
    return "with page as ("
        + messages
        + ") select page.*, a.id as file_id, a.kind as file_kind, a.status as file_status,"
        + " a.asset_id, a.width, a.height, a.duration_ms, a.error_code"
        + " from page left join message_attachments a"
        + " on a.conversation_id = :conversation and a.seq = page.seq"
        + " order by page.seq, a.position";
  }

  private final JdbcClient jdbc;

  @Override
  public void add(UUID conversation, Message message, Long replyToSeq) {
    var line = message.system();
    jdbc.sql(
            "insert into messages"
                + " (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at,"
                + " reply_to_seq, action, subjects, new_admin, shared_post_id) values"
                + " (:conversation, :seq, :sender, :client, :kind, :body, :at, :replyTo, :action,"
                + " :subjects::uuid[], :newAdmin, :post)")
        .param("post", message.sharedPostId(), Types.OTHER)
        .param("conversation", conversation)
        .param("seq", message.seq())
        .param("sender", message.senderId().value())
        .param("client", message.clientMessageId())
        .param("kind", message.kind().name())
        .param("body", line == null || line.name() == null ? message.text() : line.name())
        .param("action", line == null ? null : line.action().name(), Types.VARCHAR)
        .param(
            "subjects",
            line == null
                ? null
                : line.userIds().stream().map(it -> it.value().toString()).toArray(String[]::new))
        .param(
            "newAdmin",
            line == null || line.newAdminId() == null ? null : line.newAdminId().value(),
            Types.OTHER)
        .param("at", message.sentAt().atOffset(ZoneOffset.UTC))
        .param("replyTo", replyToSeq, Types.BIGINT)
        .update();
  }

  @Override
  public void recall(UUID conversation, long seq, Instant at) {
    // Thu hồi chồng lên trả lời hoặc thu hồi lần hai: người gọi đã khoá dòng conversations.
    jdbc.sql(
            "update messages set body = '', reply_to_seq = null, shared_post_id = null,"
                + " recalled_at = :at"
                + " where conversation_id = :conversation and seq = :seq")
        .param("conversation", conversation)
        .param("seq", seq)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void removeAll(UUID conversation) {
    jdbc.sql("delete from messages where conversation_id = :conversation")
        .param("conversation", conversation)
        .update();
  }

  @Override
  public Optional<Message> find(UUID conversation, long seq) {
    return jdbc.sql(withFiles(SELECT + " and m.seq = :seq"))
        .param("conversation", conversation)
        .param("seq", seq)
        .query(MessageRepositoryImpl::messages)
        .stream()
        .findFirst();
  }

  @Override
  public Optional<Message> findSent(UUID conversation, UserId sender, UUID clientMessageId) {
    return jdbc.sql(
            withFiles(SELECT + " and m.sender_id = :sender and m.client_message_id = :client"))
        .param("conversation", conversation)
        .param("sender", sender.value())
        .param("client", clientMessageId)
        .query(MessageRepositoryImpl::messages)
        .stream()
        .findFirst();
  }

  @Override
  public List<Message> find(UUID conversation, MessageWindow window) {
    return jdbc.sql(
            withFiles(
                SELECT
                    + " and m.seq > :above and m.seq < :below order by m.seq"
                    + (window.newest() ? " desc" : "")
                    + " limit :size"))
        .param("conversation", conversation)
        .param("above", window.above())
        .param("below", window.below())
        .param("size", window.size())
        .query(MessageRepositoryImpl::messages);
  }

  /** Gom các dòng của cùng một tin; các dòng đã xếp theo số tin rồi thứ tự file. */
  private static List<Message> messages(ResultSet rs) throws SQLException {
    var found = new ArrayList<Message>();
    List<Attachment> files = new ArrayList<>();
    while (rs.next()) {
      if (found.isEmpty() || found.getLast().seq() != rs.getLong("seq")) {
        files = new ArrayList<>();
        found.add(message(rs, files));
      }
      if (rs.getObject("file_id") != null) {
        files.add(AttachmentRepositoryImpl.attachment(rs));
      }
    }
    return found;
  }

  private static Message message(ResultSet rs, List<Attachment> files) throws SQLException {
    Long quoted = rs.getObject("quote_seq", Long.class);
    var kind = rs.getString("quote_attachment");
    var quote =
        quoted == null
            ? null
            : new Quote(
                quoted,
                new UserId(rs.getObject("quote_sender_id", UUID.class)),
                rs.getString("quote_body"),
                rs.getBoolean("quote_recalled"),
                kind == null ? null : AttachmentKind.valueOf(kind),
                rs.getBoolean("quote_post"));
    return new Message(
        rs.getLong("seq"),
        new UserId(rs.getObject("sender_id", UUID.class)),
        rs.getObject("client_message_id", UUID.class),
        MessageKind.valueOf(rs.getString("kind")),
        rs.getString("body"),
        rs.getObject("sent_at", OffsetDateTime.class).toInstant(),
        rs.getBoolean("recalled"),
        quote,
        files,
        systemLine(rs),
        rs.getObject("shared_post_id", UUID.class));
  }

  /** Đọc các cột action, subjects, system_name, new_admin; null cho tin của người dùng. */
  static SystemLine systemLine(ResultSet rs) throws SQLException {
    var action = rs.getString("action");
    if (action == null) {
      return null;
    }
    var subjects = rs.getArray("subjects");
    var newAdmin = rs.getObject("new_admin", UUID.class);
    return new SystemLine(
        SystemAction.valueOf(action),
        subjects == null
            ? List.of()
            : Arrays.stream((Object[]) subjects.getArray())
                .map(it -> new UserId((UUID) it))
                .toList(),
        rs.getString("system_name"),
        newAdmin == null ? null : new UserId(newAdmin));
  }
}
