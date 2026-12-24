package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.repository.MessageRepository;
import vt.voyager.community_service.domain.value.Message;
import vt.voyager.community_service.domain.value.MessageKind;
import vt.voyager.community_service.domain.value.MessageWindow;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class MessageRepositoryImpl implements MessageRepository {
  private static final String SELECT =
      "select seq, sender_id, client_message_id, kind, body, sent_at from messages"
          + " where conversation_id = :conversation";

  private final JdbcClient jdbc;

  @Override
  public void add(UUID conversation, Message message) {
    jdbc.sql(
            "insert into messages"
                + " (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at)"
                + " values (:conversation, :seq, :sender, :client, :kind, :body, :at)")
        .param("conversation", conversation)
        .param("seq", message.seq())
        .param("sender", message.senderId().value())
        .param("client", message.clientMessageId())
        .param("kind", message.kind().name())
        .param("body", message.text())
        .param("at", message.sentAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public Optional<Message> find(UUID conversation, long seq) {
    return jdbc.sql(SELECT + " and seq = :seq")
        .param("conversation", conversation)
        .param("seq", seq)
        .query(MessageRepositoryImpl::message)
        .optional();
  }

  @Override
  public Optional<Message> findSent(UUID conversation, UserId sender, UUID clientMessageId) {
    return jdbc.sql(SELECT + " and sender_id = :sender and client_message_id = :client")
        .param("conversation", conversation)
        .param("sender", sender.value())
        .param("client", clientMessageId)
        .query(MessageRepositoryImpl::message)
        .optional();
  }

  @Override
  public List<Message> find(UUID conversation, MessageWindow window) {
    var found =
        jdbc.sql(
                SELECT
                    + " and seq > :above and seq < :below order by seq"
                    + (window.newest() ? " desc" : "")
                    + " limit :size")
            .param("conversation", conversation)
            .param("above", window.above())
            .param("below", window.below())
            .param("size", window.size())
            .query(MessageRepositoryImpl::message)
            .list();
    return window.newest() ? found.reversed() : found;
  }

  private static Message message(ResultSet rs, int row) throws SQLException {
    return new Message(
        rs.getLong("seq"),
        new UserId(rs.getObject("sender_id", UUID.class)),
        rs.getObject("client_message_id", UUID.class),
        MessageKind.valueOf(rs.getString("kind")),
        rs.getString("body"),
        rs.getObject("sent_at", OffsetDateTime.class).toInstant());
  }
}
