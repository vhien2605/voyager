package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.Message;
import vt.voyager.community_service.domain.repository.MessageRepository;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.MessageId;
import vt.voyager.community_service.domain.value.MessageKind;
import vt.voyager.community_service.domain.value.SystemAction;
import vt.voyager.community_service.domain.value.SystemLine;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class MessageRepositoryImpl implements MessageRepository {
  private final JdbcClient jdbc;

  @Override
  public void add(Message message) {
    var line = message.line();
    jdbc.sql(
            "insert into messages"
                + " (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at,"
                + " reply_to_seq, action, subjects, new_admin, shared_post_id) values"
                + " (:conversation, :seq, :sender, :client, :kind, :body, :at, :replyTo, :action,"
                + " :subjects::uuid[], :newAdmin, :post)")
        .param("post", message.sharedPostId(), Types.OTHER)
        .param("conversation", message.id().conversation().value())
        .param("seq", message.id().seq())
        .param("sender", message.sender().value())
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
        .param("replyTo", message.replyTo(), Types.BIGINT)
        .update();
  }

  @Override
  public void save(Message message) {
    // Thu hồi chồng lên trả lời hoặc thu hồi lần hai: người gọi đã khoá dòng conversations.
    jdbc.sql(
            "update messages set body = :body, reply_to_seq = :replyTo, recalled_at = :at,"
                + " shared_post_id = :post"
                + " where conversation_id = :conversation and seq = :seq")
        .param("conversation", message.id().conversation().value())
        .param("seq", message.id().seq())
        .param("body", message.text())
        .param("replyTo", message.replyTo(), Types.BIGINT)
        .param("post", message.sharedPostId(), Types.OTHER)
        .param(
            "at",
            message.recalledAt() == null ? null : message.recalledAt().atOffset(ZoneOffset.UTC),
            Types.TIMESTAMP_WITH_TIMEZONE)
        .update();
  }

  @Override
  public Optional<Message> find(MessageId id) {
    return jdbc.sql(
            "select sender_id, client_message_id, kind, sent_at, reply_to_seq, recalled_at,"
                + " shared_post_id,"
                // Body của System line là tên nhóm, không phải chữ của tin.
                + " case when kind = 'SYSTEM' then '' else body end as body,"
                + " case when kind = 'SYSTEM' then nullif(body, '') end as system_name,"
                + " action, subjects, new_admin"
                + " from messages where conversation_id = :conversation and seq = :seq")
        .param("conversation", id.conversation().value())
        .param("seq", id.seq())
        .query((rs, row) -> message(id, rs))
        .optional();
  }

  private static Message message(MessageId id, ResultSet rs) throws SQLException {
    var recalled = rs.getObject("recalled_at", OffsetDateTime.class);
    return Message.reconstitute(
        id,
        new UserId(rs.getObject("sender_id", UUID.class)),
        rs.getObject("client_message_id", UUID.class),
        MessageKind.valueOf(rs.getString("kind")),
        rs.getString("body"),
        rs.getObject("reply_to_seq", Long.class),
        rs.getObject("sent_at", OffsetDateTime.class).toInstant(),
        recalled == null ? null : recalled.toInstant(),
        systemLine(rs),
        rs.getObject("shared_post_id", UUID.class));
  }

  @Override
  public void removeAll(ConversationId conversation) {
    jdbc.sql("delete from messages where conversation_id = :conversation")
        .param("conversation", conversation.value())
        .update();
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
