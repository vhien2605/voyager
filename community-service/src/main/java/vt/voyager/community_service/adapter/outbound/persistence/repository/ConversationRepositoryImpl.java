package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.ConversationSummary;
import vt.voyager.community_service.domain.value.Member;
import vt.voyager.community_service.domain.value.MemberRole;
import vt.voyager.community_service.domain.value.Message;
import vt.voyager.community_service.domain.value.MessageKind;
import vt.voyager.community_service.domain.value.PageCursor;
import vt.voyager.community_service.domain.value.UserId;

/** Thứ tự của một cặp UUID luôn tính bằng least/greatest của PostgreSQL; Java xếp UUID khác. */
@Repository
@RequiredArgsConstructor
public class ConversationRepositoryImpl implements ConversationRepository {
  private static final String SELECT =
      "select kind, name, version, last_seq from conversations where id = :id";

  private record Header(String kind, String name, long version, long lastSeq) {}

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
  public Optional<Conversation> find(UUID id) {
    // Thành viên đọc trước last_seq: tin tới giữa hai câu chỉ làm lastSeq lớn hơn con trỏ, không
    // bao giờ ngược lại.
    var members = members(id);
    return header(id, SELECT).map(it -> conversation(id, it, members));
  }

  @Override
  public Optional<Conversation> lock(UUID id) {
    // Khoá dòng conversations rồi mới đọc thành viên, để thấy đúng trạng thái sau khi chờ khoá.
    return header(id, SELECT + " for update").map(it -> conversation(id, it, members(id)));
  }

  private Optional<Header> header(UUID id, String sql) {
    return jdbc.sql(sql).param("id", id).query(Header.class).optional();
  }

  private static Conversation conversation(UUID id, Header it, List<Member> members) {
    return new Conversation(
        id, ConversationKind.valueOf(it.kind()), it.name(), it.version(), it.lastSeq(), members);
  }

  private List<Member> members(UUID id) {
    return jdbc.sql(
            "select user_id, role, delivered_seq, read_seq, muted from conversation_members"
                + " where conversation_id = :id order by joined_seq, joined_position, user_id")
        .param("id", id)
        .query(
            (rs, row) ->
                new Member(
                    new UserId(rs.getObject("user_id", UUID.class)),
                    MemberRole.valueOf(rs.getString("role")),
                    rs.getLong("delivered_seq"),
                    rs.getLong("read_seq"),
                    rs.getBoolean("muted")))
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
  public Optional<UUID> findGroup(UserId creator, UUID clientRequestId) {
    return jdbc.sql(
            "select id from conversations"
                + " where created_by = :creator and client_request_id = :request")
        .param("creator", creator.value())
        .param("request", clientRequestId)
        .query(UUID.class)
        .optional();
  }

  @Override
  public boolean createGroup(
      UUID id, String name, UserId creator, UUID clientRequestId, Instant now) {
    // Bản song song của cùng yêu cầu chờ ở đây tới khi bản trước commit, rồi nhận 0 dòng.
    return jdbc.sql(
                "insert into conversations"
                    + " (id, kind, name, created_at, created_by, client_request_id)"
                    + " values (:id, 'GROUP', :name, :now, :creator, :request)"
                    + " on conflict (created_by, client_request_id) do nothing")
            .param("id", id)
            .param("name", name)
            .param("now", now.atOffset(ZoneOffset.UTC))
            .param("creator", creator.value())
            .param("request", clientRequestId)
            .update()
        > 0;
  }

  @Override
  public void addMembers(UUID id, List<UserId> members, long joinedSeq, Instant now) {
    jdbc.sql(
            "insert into conversation_members"
                + " (conversation_id, user_id, role, joined_at, joined_seq, joined_position)"
                + " select :id, t.member, 'MEMBER', :now, :seq, t.position"
                + " from unnest(:members::uuid[]) with ordinality as t(member, position)")
        .param("id", id)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .param("seq", joinedSeq)
        .param("members", members.stream().map(it -> it.value().toString()).toArray(String[]::new))
        .update();
  }

  @Override
  public void promote(UUID id, UserId member) {
    jdbc.sql(
            "update conversation_members set role = 'ADMIN'"
                + " where conversation_id = :id and user_id = :user")
        .param("id", id)
        .param("user", member.value())
        .update();
  }

  @Override
  public void removeMember(UUID id, UserId member) {
    jdbc.sql(
            "delete from conversation_members where conversation_id = :id and user_id = :user")
        .param("id", id)
        .param("user", member.value())
        .update();
  }

  @Override
  public void rename(UUID id, String name) {
    // Người gọi đã khoá dòng và so version.
    jdbc.sql("update conversations set name = :name, version = version + 1 where id = :id")
        .param("id", id)
        .param("name", name)
        .update();
  }

  @Override
  public void delete(UUID id) {
    jdbc.sql("delete from conversations where id = :id").param("id", id).update();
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
  public boolean markDelivered(UUID id, UserId member, long seq) {
    // Hai tab đọc hai trang cùng lúc (lost update): một UPDATE có điều kiện, chỉ tiến.
    return jdbc.sql(
                "update conversation_members set delivered_seq = :seq"
                    + " where conversation_id = :id and user_id = :user and delivered_seq < :seq")
            .param("id", id)
            .param("user", member.value())
            .param("seq", seq)
            .update()
        > 0;
  }

  @Override
  public List<UUID> markDelivered(UserId member, Map<UUID, Long> seqs) {
    var ids = List.copyOf(seqs.keySet());
    // Hai tab cùng tải danh sách (deadlock, lost update): một câu lệnh, khoá các dòng theo thứ tự
    // id cuộc trò chuyện, chỉ tiến.
    return jdbc.sql(
            "with target as (select * from unnest(:ids::uuid[], :seqs::bigint[]) as t(id, seq)),"
                + " locked as (select m.conversation_id, t.seq from conversation_members m"
                + " join target t on t.id = m.conversation_id"
                + " where m.user_id = :user and m.delivered_seq < t.seq"
                + " order by m.conversation_id for update of m)"
                + " update conversation_members m set delivered_seq = l.seq from locked l"
                + " where m.conversation_id = l.conversation_id and m.user_id = :user"
                + " returning m.conversation_id")
        .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new))
        .param("seqs", ids.stream().map(seqs::get).toArray(Long[]::new))
        .param("user", member.value())
        .query(UUID.class)
        .list();
  }

  @Override
  public boolean markRead(UUID id, UserId member, long seq) {
    // Hai thiết bị cùng báo Đã xem (lost update): một UPDATE có điều kiện, chỉ tiến. greatest giữ
    // read_seq <= delivered_seq.
    return jdbc.sql(
                "update conversation_members m set read_seq = least(:seq, c.last_seq),"
                    + " delivered_seq = greatest(m.delivered_seq, least(:seq, c.last_seq))"
                    + " from conversations c where c.id = m.conversation_id"
                    + " and m.conversation_id = :id and m.user_id = :user"
                    + " and m.read_seq < least(:seq, c.last_seq)")
            .param("id", id)
            .param("user", member.value())
            .param("seq", seq)
            .update()
        > 0;
  }

  @Override
  public boolean mute(UUID id, UserId member, boolean muted) {
    // Hai tab cùng bấm: điều kiện muted <> :muted nên chỉ một lần được tính là đổi.
    return jdbc.sql(
                "update conversation_members set muted = :muted"
                    + " where conversation_id = :id and user_id = :user and muted <> :muted")
            .param("id", id)
            .param("user", member.value())
            .param("muted", muted)
            .update()
        > 0;
  }

  @Override
  public boolean isMember(UUID id, UserId user) {
    return jdbc.sql(
            "select exists(select 1 from conversation_members"
                + " where conversation_id = :id and user_id = :user)")
        .param("id", id)
        .param("user", user.value())
        .query(Boolean.class)
        .single();
  }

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
              .param("after", after.id());
    }
    return query.query(ConversationRepositoryImpl::summary).list();
  }

  @Override
  public List<ConversationSummary> summaries(UserId user, Collection<UUID> ids) {
    return jdbc.sql(SUMMARIES + " and c.id = any(:ids::uuid[])")
        .param("user", user.value())
        .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new))
        .query(ConversationRepositoryImpl::summary)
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
        new Message(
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
