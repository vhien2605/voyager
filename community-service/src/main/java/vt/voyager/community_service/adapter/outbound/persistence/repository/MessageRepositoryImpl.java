package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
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
import vt.voyager.community_service.domain.value.Quote;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class MessageRepositoryImpl implements MessageRepository {
  // Trích dẫn đọc từ tin gốc theo khoá chính trong cùng câu lệnh, nên luôn khớp với tin gốc. Đây là
  // chỗ duy nhất cắt chữ trích dẫn; left() của PostgreSQL đếm theo điểm mã.
  private static final String SELECT =
      "select m.seq, m.sender_id, m.client_message_id, m.kind, m.body, m.sent_at,"
          + " m.recalled_at is not null as recalled, q.seq as quote_seq,"
          + " q.sender_id as quote_sender_id, left(q.body, "
          + Quote.MAX_CHARS
          + ") as quote_body, q.recalled_at is not null as quote_recalled"
          + " from messages m left join messages q"
          + " on q.conversation_id = m.conversation_id and q.seq = m.reply_to_seq"
          + " where m.conversation_id = :conversation";

  private final JdbcClient jdbc;

  @Override
  public void add(UUID conversation, Message message, Long replyToSeq) {
    jdbc.sql(
            "insert into messages"
                + " (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at,"
                + " reply_to_seq) values (:conversation, :seq, :sender, :client, :kind, :body, :at,"
                + " :replyTo)")
        .param("conversation", conversation)
        .param("seq", message.seq())
        .param("sender", message.senderId().value())
        .param("client", message.clientMessageId())
        .param("kind", message.kind().name())
        .param("body", message.text())
        .param("at", message.sentAt().atOffset(ZoneOffset.UTC))
        .param("replyTo", replyToSeq, Types.BIGINT)
        .update();
  }

  @Override
  public void recall(UUID conversation, long seq, Instant at) {
    // Thu hồi chồng lên trả lời hoặc thu hồi lần hai: người gọi đã khoá dòng conversations.
    jdbc.sql(
            "update messages set body = '', reply_to_seq = null, recalled_at = :at"
                + " where conversation_id = :conversation and seq = :seq")
        .param("conversation", conversation)
        .param("seq", seq)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public Optional<Message> find(UUID conversation, long seq) {
    return jdbc.sql(SELECT + " and m.seq = :seq")
        .param("conversation", conversation)
        .param("seq", seq)
        .query(MessageRepositoryImpl::message)
        .optional();
  }

  @Override
  public Optional<Message> findSent(UUID conversation, UserId sender, UUID clientMessageId) {
    return jdbc.sql(SELECT + " and m.sender_id = :sender and m.client_message_id = :client")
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
                    + " and m.seq > :above and m.seq < :below order by m.seq"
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
    Long quoted = rs.getObject("quote_seq", Long.class);
    var quote =
        quoted == null
            ? null
            : new Quote(
                quoted,
                new UserId(rs.getObject("quote_sender_id", UUID.class)),
                rs.getString("quote_body"),
                rs.getBoolean("quote_recalled"));
    return new Message(
        rs.getLong("seq"),
        new UserId(rs.getObject("sender_id", UUID.class)),
        rs.getObject("client_message_id", UUID.class),
        MessageKind.valueOf(rs.getString("kind")),
        rs.getString("body"),
        rs.getObject("sent_at", OffsetDateTime.class).toInstant(),
        rs.getBoolean("recalled"),
        quote);
  }
}
