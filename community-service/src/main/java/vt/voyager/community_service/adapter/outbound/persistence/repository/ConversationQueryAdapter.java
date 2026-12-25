package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.dto.ConversationSummary;
import vt.voyager.community_service.application.dto.MessageView;
import vt.voyager.community_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.MessageKind;
import vt.voyager.community_service.domain.value.PageCursor;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class ConversationQueryAdapter implements ConversationQueryPort {
  // Một câu lệnh, tin cuối lấy theo khoá chính; không có tin thì không nối được nên không hiện.
  private static final String SUMMARIES =
      "select c.id, c.kind, c.name, c.last_message_at, me.delivered_seq, me.read_seq, me.muted,"
          + " peer.user_id as peer_id, last.seq, last.sender_id, last.kind as message_kind,"
          + " case when last.kind = 'SYSTEM' then '' else left(last.body, 200) end as body,"
          + " last.sent_at, last.action, last.subjects, last.new_admin, last.shared_post_id,"
          + " case when last.kind = 'SYSTEM' then nullif(last.body, '') end as system_name,"
          + " last.recalled_at is not null as recalled,"
          + " (select count(*) from message_attachments f"
          + " where f.conversation_id = c.id and f.seq = last.seq) as files,"
          + " (select f.kind from message_attachments f"
          + " where f.conversation_id = c.id and f.seq = last.seq"
          + " order by f.position limit 1) as file_kind,"
          // Theo từng dòng, không dựa vào thứ tự hay giới hạn của danh sách; cuộc riêng ra rỗng.
          + " array(select x.user_id from conversation_members x"
          + " where c.kind = 'GROUP' and x.conversation_id = c.id and x.user_id <> me.user_id"
          + " order by x.joined_seq, x.joined_position, x.user_id limit "
          + ConversationSummary.FACES
          + ") as faces"
          + " from conversation_members me"
          + " join conversations c on c.id = me.conversation_id"
          + " join messages last on last.conversation_id = c.id and last.seq = c.last_seq"
          + " left join conversation_members peer on c.kind = 'DIRECT'"
          + " and peer.conversation_id = c.id and peer.user_id <> me.user_id"
          + " where me.user_id = :user";
  private static final String NEWEST_FIRST =
      " order by c.last_message_at desc, c.id desc limit :limit";

  private final JdbcClient jdbc;

  @Override
  public List<ConversationSummary> summaries(UserId user, PageCursor after, int limit) {
    var query =
        jdbc.sql(
                SUMMARIES
                    + (after == null ? "" : " and (c.last_message_at, c.id) < (:at, :after)")
                    + NEWEST_FIRST)
            .param("user", user.value())
            .param("limit", limit);
    if (after != null) {
      query =
          query
              .param("at", after.lastMessageAt().atOffset(ZoneOffset.UTC))
              .param("after", after.conversationId());
    }
    return query.query(ConversationQueryAdapter::summary).list();
  }

  @Override
  public List<ConversationSummary> summaries(UserId user, Collection<UUID> ids) {
    return jdbc.sql(SUMMARIES + " and c.id = any(:ids::uuid[])")
        .param("user", user.value())
        .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new))
        .query(ConversationQueryAdapter::summary)
        .list();
  }

  private static ConversationSummary summary(ResultSet rs, int row) throws SQLException {
    var peer = rs.getObject("peer_id", UUID.class);
    var file = rs.getString("file_kind");
    return new ConversationSummary(
        rs.getObject("id", UUID.class),
        ConversationKind.valueOf(rs.getString("kind")),
        rs.getString("name"),
        peer == null ? null : new UserId(peer),
        new MessageView(
            rs.getLong("seq"),
            new UserId(rs.getObject("sender_id", UUID.class)),
            null,
            MessageKind.valueOf(rs.getString("message_kind")),
            rs.getString("body"),
            rs.getObject("sent_at", OffsetDateTime.class).toInstant(),
            rs.getBoolean("recalled"),
            null,
            List.of(),
            MessageRepositoryImpl.systemLine(rs),
            rs.getObject("shared_post_id", UUID.class)),
        rs.getObject("last_message_at", OffsetDateTime.class).toInstant(),
        rs.getLong("delivered_seq"),
        rs.getLong("read_seq"),
        rs.getBoolean("muted"),
        file == null ? null : AttachmentKind.valueOf(file),
        rs.getInt("files"),
        Arrays.stream((Object[]) rs.getArray("faces").getArray())
            .map(it -> new UserId((UUID) it))
            .toList());
  }

  @Override
  public int unreadCount(UserId user) {
    return jdbc.sql(
            "select count(*) from conversation_members m"
                + " join conversations c on c.id = m.conversation_id"
                + " where m.user_id = :user and c.last_seq > m.read_seq and not m.muted")
        .param("user", user.value())
        .query(Integer.class)
        .single();
  }
}
