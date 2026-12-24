package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.Member;
import vt.voyager.community_service.domain.value.MemberRole;
import vt.voyager.community_service.domain.value.UserId;

/** Thứ tự của một cặp UUID luôn tính bằng least/greatest của PostgreSQL; Java xếp UUID khác. */
@Repository
@RequiredArgsConstructor
public class ConversationRepositoryImpl implements ConversationRepository {
  private static final String SELECT =
      "select kind, name, version, last_seq from conversations where id = :id";

  private record Header(String kind, String name, long version, long lastSeq) {}

  private final JdbcClient jdbc;

  @Override
  public Optional<Conversation> find(UUID id) {
    return load(id, SELECT);
  }

  @Override
  public Optional<Conversation> lock(UUID id) {
    return load(id, SELECT + " for update");
  }

  /** Đọc dòng conversations trước (và khoá nếu cần), rồi mới đọc thành viên. */
  private Optional<Conversation> load(UUID id, String sql) {
    return jdbc.sql(sql)
        .param("id", id)
        .query(Header.class)
        .optional()
        .map(
            it ->
                new Conversation(
                    id,
                    ConversationKind.valueOf(it.kind()),
                    it.name(),
                    it.version(),
                    it.lastSeq(),
                    members(id)));
  }

  private List<Member> members(UUID id) {
    return jdbc.sql(
            "select user_id, role, delivered_seq, read_seq from conversation_members"
                + " where conversation_id = :id order by user_id")
        .param("id", id)
        .query(
            (rs, row) ->
                new Member(
                    new UserId(rs.getObject("user_id", UUID.class)),
                    MemberRole.valueOf(rs.getString("role")),
                    rs.getLong("delivered_seq"),
                    rs.getLong("read_seq")))
        .list();
  }

  @Override
  public Optional<UUID> findDirect(UserId one, UserId other) {
    return jdbc.sql(
            "select id from conversations where direct_low = least(:one::uuid, :other::uuid)"
                + " and direct_high = greatest(:one::uuid, :other::uuid)")
        .param("one", one.value())
        .param("other", other.value())
        .query(UUID.class)
        .optional();
  }

  @Override
  public UUID createDirect(UUID id, UserId one, UserId other, Instant now) {
    // Hai người cùng mở lần đầu: unique (direct_low, direct_high) và on conflict giữ một cuộc.
    int created =
        jdbc.sql(
                "insert into conversations (id, kind, direct_low, direct_high, created_at)"
                    + " values (:id, 'DIRECT', least(:one::uuid, :other::uuid),"
                    + " greatest(:one::uuid, :other::uuid), :now)"
                    + " on conflict (direct_low, direct_high) do nothing")
            .param("id", id)
            .param("one", one.value())
            .param("other", other.value())
            .param("now", now.atOffset(ZoneOffset.UTC))
            .update();
    if (created == 0) {
      return findDirect(one, other).orElseThrow();
    }
    jdbc.sql(
            "insert into conversation_members (conversation_id, user_id, role, joined_at)"
                + " values (:id, :one, 'MEMBER', :now), (:id, :other, 'MEMBER', :now)")
        .param("id", id)
        .param("one", one.value())
        .param("other", other.value())
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();
    return id;
  }

  @Override
  public void recordMessage(UUID id, long seq, Instant sentAt) {
    jdbc.sql("update conversations set last_seq = :seq, last_message_at = :at where id = :id")
        .param("id", id)
        .param("seq", seq)
        .param("at", sentAt.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void markSent(UUID id, UserId sender, long seq) {
    // Lần đọc song song cũng ghi dòng này: greatest trong một câu lệnh nên không lùi.
    jdbc.sql(
            "update conversation_members set delivered_seq = greatest(delivered_seq, :seq),"
                + " read_seq = greatest(read_seq, :seq)"
                + " where conversation_id = :id and user_id = :user")
        .param("id", id)
        .param("user", sender.value())
        .param("seq", seq)
        .update();
  }

  @Override
  public void markDelivered(UUID id, UserId member, long seq) {
    // Hai tab đọc hai trang cùng lúc (lost update): một UPDATE có điều kiện, chỉ tiến.
    jdbc.sql(
            "update conversation_members set delivered_seq = :seq"
                + " where conversation_id = :id and user_id = :user and delivered_seq < :seq")
        .param("id", id)
        .param("user", member.value())
        .param("seq", seq)
        .update();
  }

  @Override
  public int unreadCount(UserId user) {
    return jdbc.sql(
            "select count(*) from conversation_members m"
                + " join conversations c on c.id = m.conversation_id"
                + " where m.user_id = :user and c.last_seq > m.read_seq")
        .param("user", user.value())
        .query(Integer.class)
        .single();
  }
}
