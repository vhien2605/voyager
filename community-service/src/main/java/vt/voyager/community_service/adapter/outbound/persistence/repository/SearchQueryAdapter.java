package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.application.dto.ConversationTitle;
import vt.voyager.community_service.application.dto.SearchHit;
import vt.voyager.community_service.application.port.outbound.SearchQueryPort;
import vt.voyager.community_service.domain.value.SearchCursor;
import vt.voyager.community_service.domain.value.SearchTerm;
import vt.voyager.community_service.domain.value.UserId;

@Repository
public class SearchQueryAdapter implements SearchQueryPort {
  // Quyền nằm ngay trong câu lệnh: chỉ đi từ dòng thành viên của người tìm. Mỗi cuộc dừng ở các
  // tin trùng mới nhất theo seq: giờ gửi đọc khi đang khoá dòng cuộc trò chuyện nên trong một cuộc
  // sent_at không lùi khi seq tăng, mới nhất theo seq cũng là mới nhất theo sent_at.
  private static final String HITS =
      "select m.conversation_id, m.seq, m.sender_id, m.sent_at, m.body"
          + " from conversation_members me"
          + " cross join lateral ("
          + "select conversation_id, seq, sender_id, sent_at, body from messages"
          + " where conversation_id = me.conversation_id"
          + " and kind = 'TEXT' and recalled_at is null"
          + " and search_text like '%' || like_literal(fold_text(:q)) || '%'";
  private static final String BEFORE_CURSOR =
      " and (sent_at, conversation_id, seq) < (:at, :after, :seq)";
  private static final String PER_CONVERSATION =
      " order by seq desc limit :limit) m where me.user_id = :user";

  private final JdbcClient jdbc;
  private final TransactionTemplate readOnly;

  public SearchQueryAdapter(JdbcClient jdbc, PlatformTransactionManager transactions) {
    this.jdbc = jdbc;
    // Template riêng: không đổi thiết lập của bean dùng chung.
    this.readOnly = new TransactionTemplate(transactions);
    this.readOnly.setReadOnly(true);
  }

  @Override
  public List<SearchHit> messages(
      UserId user, SearchTerm term, UUID conversationId, SearchCursor after, int limit) {
    var sql = new StringBuilder(HITS);
    if (after != null) {
      sql.append(BEFORE_CURSOR);
    }
    sql.append(PER_CONVERSATION);
    if (conversationId != null) {
      sql.append(" and me.conversation_id = :conversation");
    }
    sql.append(" order by m.sent_at desc, m.conversation_id desc, m.seq desc limit :limit");
    var query =
        jdbc.sql(sql.toString())
            .param("user", user.value())
            .param("q", term.value())
            .param("limit", limit);
    if (conversationId != null) {
      query = query.param("conversation", conversationId);
    }
    if (after != null) {
      query =
          query
              .param("at", after.sentAt().atOffset(ZoneOffset.UTC))
              .param("after", after.conversationId())
              .param("seq", after.seq());
    }
    var hits =
        query.query(
            (rs, row) ->
                new SearchHit(
                    rs.getObject("conversation_id", UUID.class),
                    rs.getLong("seq"),
                    new UserId(rs.getObject("sender_id", UUID.class)),
                    rs.getObject("sent_at", OffsetDateTime.class).toInstant(),
                    rs.getString("body")));
    // Từ lần thứ 10 trên một kết nối, PostgreSQL đổi sang một kế hoạch chung không biết từ khoá:
    // từ phổ biến mất 8 đến 11 giây. "set local" nên chỉ có hiệu lực trong giao dịch này.
    return readOnly.execute(
        status -> {
          jdbc.sql("set local plan_cache_mode = force_custom_plan").update();
          return hits.list();
        });
  }

  @Override
  public List<ConversationTitle> titles(UserId user) {
    return jdbc.sql(
            "select c.id, c.name, peer.user_id as peer_id from conversation_members me"
                + " join conversations c on c.id = me.conversation_id"
                + " left join conversation_members peer on c.kind = 'DIRECT'"
                + " and peer.conversation_id = c.id and peer.user_id <> me.user_id"
                + " where me.user_id = :user and c.last_seq > 0"
                + " order by c.last_message_at desc, c.id desc")
        .param("user", user.value())
        .query(
            (rs, row) -> {
              var peer = rs.getObject("peer_id", UUID.class);
              return new ConversationTitle(
                  rs.getObject("id", UUID.class),
                  rs.getString("name"),
                  peer == null ? null : new UserId(peer));
            })
        .list();
  }
}
