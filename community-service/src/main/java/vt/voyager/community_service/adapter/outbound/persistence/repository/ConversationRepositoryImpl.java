package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.aggregate.Member;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.MemberRole;
import vt.voyager.community_service.domain.value.UserId;

/** Thứ tự của một cặp UUID luôn tính bằng least/greatest của PostgreSQL; Java xếp UUID khác. */
@Repository
@RequiredArgsConstructor
public class ConversationRepositoryImpl implements ConversationRepository {
  private static final String SELECT =
      "select kind, name, version, last_seq, last_message_at from conversations where id = :id";

  private record Header(
      String kind, String name, long version, long lastSeq, OffsetDateTime lastMessageAt) {}

  private final JdbcClient jdbc;

  @Override
  public Optional<Conversation> find(ConversationId id) {
    // Thành viên đọc trước last_seq: tin tới giữa hai câu chỉ làm lastSeq lớn hơn con trỏ, không
    // bao giờ ngược lại.
    var members = members(id);
    return header(id, SELECT).map(it -> conversation(id, it, members));
  }

  @Override
  public Optional<Conversation> lock(ConversationId id) {
    // Khoá dòng conversations rồi mới đọc thành viên, để thấy đúng trạng thái sau khi chờ khoá.
    return header(id, SELECT + " for update").map(it -> conversation(id, it, members(id)));
  }

  private Optional<Header> header(ConversationId id, String sql) {
    return jdbc.sql(sql).param("id", id.value()).query(Header.class).optional();
  }

  private static Conversation conversation(ConversationId id, Header it, List<Member> members) {
    return Conversation.reconstitute(
        id,
        ConversationKind.valueOf(it.kind()),
        it.name(),
        it.version(),
        it.lastSeq(),
        it.lastMessageAt() == null ? null : it.lastMessageAt().toInstant(),
        members);
  }

  private List<Member> members(ConversationId id) {
    return jdbc.sql(
            "select user_id, role, delivered_seq, read_seq, muted, joined_seq, joined_position,"
                + " joined_at from conversation_members"
                + " where conversation_id = :id order by joined_seq, joined_position, user_id")
        .param("id", id.value())
        .query(
            (rs, row) ->
                Member.reconstitute(
                    new UserId(rs.getObject("user_id", UUID.class)),
                    MemberRole.valueOf(rs.getString("role")),
                    rs.getLong("delivered_seq"),
                    rs.getLong("read_seq"),
                    rs.getBoolean("muted"),
                    rs.getLong("joined_seq"),
                    rs.getInt("joined_position"),
                    rs.getObject("joined_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  @Override
  public Optional<ConversationId> findDirect(UserId one, UserId other) {
    return jdbc.sql(
            "select id from conversations where direct_low = least(:one::uuid, :other::uuid)"
                + " and direct_high = greatest(:one::uuid, :other::uuid)")
        .param("one", one.value())
        .param("other", other.value())
        .query(UUID.class)
        .optional()
        .map(ConversationId::new);
  }

  @Override
  public ConversationId add(Conversation direct) {
    var one = direct.members().getFirst();
    var other = direct.members().getLast();
    // Hai người cùng mở lần đầu: unique (direct_low, direct_high) và on conflict giữ một cuộc.
    int created =
        jdbc.sql(
                "insert into conversations (id, kind, direct_low, direct_high, created_at)"
                    + " values (:id, 'DIRECT', least(:one::uuid, :other::uuid),"
                    + " greatest(:one::uuid, :other::uuid), :now)"
                    + " on conflict (direct_low, direct_high) do nothing")
            .param("id", direct.id().value())
            .param("one", one.userId().value())
            .param("other", other.userId().value())
            .param("now", one.joinedAt().atOffset(ZoneOffset.UTC))
            .update();
    if (created == 0) {
      return findDirect(one.userId(), other.userId()).orElseThrow();
    }
    insertMembers(direct);
    return direct.id();
  }

  @Override
  public Optional<ConversationId> findGroup(UserId creator, UUID clientRequestId) {
    return jdbc.sql(
            "select id from conversations"
                + " where created_by = :creator and client_request_id = :request")
        .param("creator", creator.value())
        .param("request", clientRequestId)
        .query(UUID.class)
        .optional()
        .map(ConversationId::new);
  }

  @Override
  public boolean add(Conversation group, UserId creator, UUID clientRequestId) {
    // Bản song song của cùng yêu cầu chờ ở đây tới khi bản trước commit, rồi nhận 0 dòng.
    int created =
        jdbc.sql(
                "insert into conversations"
                    + " (id, kind, name, created_at, created_by, client_request_id, last_seq,"
                    + " last_message_at)"
                    + " values (:id, 'GROUP', :name, :now, :creator, :request, :seq, :at)"
                    + " on conflict (created_by, client_request_id) do nothing")
            .param("id", group.id().value())
            .param("name", group.name())
            .param("now", group.joined().getFirst().joinedAt().atOffset(ZoneOffset.UTC))
            .param("creator", creator.value())
            .param("request", clientRequestId)
            .param("seq", group.lastSeq())
            .param("at", group.lastMessageAt().atOffset(ZoneOffset.UTC))
            .update();
    if (created == 0) {
      return false;
    }
    insertMembers(group);
    return true;
  }

  @Override
  public void save(Conversation conversation) {
    // Lost update ở số tin, phiên bản và người vào ra: người gọi đã khoá dòng conversations.
    var id = conversation.id().value();
    jdbc.sql(
            "update conversations set name = :name, version = :version, last_seq = :seq,"
                + " last_message_at = :at where id = :id")
        .param("id", id)
        .param("name", conversation.name(), Types.VARCHAR)
        .param("version", conversation.version())
        .param("seq", conversation.lastSeq())
        .param("at", conversation.lastMessageAt().atOffset(ZoneOffset.UTC))
        .update();
    // Xoá người rời trước khi đổi vai trò: chỉ mục unique chỉ cho một ADMIN.
    if (!conversation.left().isEmpty()) {
      jdbc.sql(
              "delete from conversation_members"
                  + " where conversation_id = :id and user_id = any(:users::uuid[])")
          .param("id", id)
          .param("users", uuids(conversation.left()))
          .update();
    }
    var changed = conversation.changed();
    if (!changed.isEmpty()) {
      // Đã xem, tắt thông báo ghi dòng này không qua khoá trên: greatest nên con trỏ không lùi, và
      // không ghi cột muted.
      jdbc.sql(
              "update conversation_members m set role = t.role,"
                  + " delivered_seq = greatest(m.delivered_seq, t.delivered),"
                  + " read_seq = greatest(m.read_seq, t.seen)"
                  + " from unnest(:users::uuid[], :roles::text[], :delivered::bigint[],"
                  + " :seen::bigint[]) as t(member, role, delivered, seen)"
                  + " where m.conversation_id = :id and m.user_id = t.member")
          .param("id", id)
          .param("users", uuids(changed.stream().map(Member::userId).toList()))
          .param("roles", changed.stream().map(it -> it.role().name()).toArray(String[]::new))
          .param("delivered", changed.stream().map(Member::deliveredSeq).toArray(Long[]::new))
          .param("seen", changed.stream().map(Member::readSeq).toArray(Long[]::new))
          .update();
    }
    if (!conversation.joined().isEmpty()) {
      insertMembers(conversation);
    }
  }

  private void insertMembers(Conversation conversation) {
    var joined = conversation.joined();
    jdbc.sql(
            "insert into conversation_members (conversation_id, user_id, role, joined_at,"
                + " joined_seq, joined_position, delivered_seq, read_seq)"
                + " select :id, t.member, t.role, :now, t.seq, t.position, t.delivered, t.seen"
                + " from unnest(:users::uuid[], :roles::text[], :seqs::bigint[],"
                + " :positions::int[], :delivered::bigint[], :seen::bigint[])"
                + " as t(member, role, seq, position, delivered, seen)")
        .param("id", conversation.id().value())
        // Những người vào cùng một lượt có cùng giờ vào.
        .param("now", joined.getFirst().joinedAt().atOffset(ZoneOffset.UTC))
        .param("users", uuids(joined.stream().map(Member::userId).toList()))
        .param("roles", joined.stream().map(it -> it.role().name()).toArray(String[]::new))
        .param("seqs", joined.stream().map(Member::joinedSeq).toArray(Long[]::new))
        .param("positions", joined.stream().map(Member::joinedPosition).toArray(Integer[]::new))
        .param("delivered", joined.stream().map(Member::deliveredSeq).toArray(Long[]::new))
        .param("seen", joined.stream().map(Member::readSeq).toArray(Long[]::new))
        .update();
  }

  private static String[] uuids(List<UserId> users) {
    return users.stream().map(it -> it.value().toString()).toArray(String[]::new);
  }

  @Override
  public void remove(ConversationId id) {
    jdbc.sql("delete from conversation_members where conversation_id = :id")
        .param("id", id.value())
        .update();
    jdbc.sql("delete from conversations where id = :id").param("id", id.value()).update();
  }

  @Override
  public boolean markDelivered(ConversationId id, UserId member, long seq) {
    // Không qua aggregate: ai cũng ghi dòng của chính mình; qua Conversation thì phải khoá nó và cả
    // nhóm chờ nhau và chờ người đang gửi.
    // Hai tab đọc hai trang cùng lúc (lost update): một UPDATE có điều kiện, chỉ tiến.
    return jdbc.sql(
                "update conversation_members set delivered_seq = :seq"
                    + " where conversation_id = :id and user_id = :user and delivered_seq < :seq")
            .param("id", id.value())
            .param("user", member.value())
            .param("seq", seq)
            .update()
        > 0;
  }

  @Override
  public List<ConversationId> markDelivered(UserId member, Map<ConversationId, Long> seqs) {
    var ids = List.copyOf(seqs.keySet());
    // Không qua aggregate: như markDelivered một cuộc.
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
        .param("ids", ids.stream().map(it -> it.value().toString()).toArray(String[]::new))
        .param("seqs", ids.stream().map(seqs::get).toArray(Long[]::new))
        .param("user", member.value())
        .query((rs, row) -> new ConversationId(rs.getObject("conversation_id", UUID.class)))
        .list();
  }

  @Override
  public boolean markRead(ConversationId id, UserId member, long seq) {
    // Không qua aggregate: chỉ ghi dòng của chính mình, không bắt 50 người chờ khoá cuộc trò chuyện.
    // Hai thiết bị cùng báo Đã xem (lost update): một UPDATE có điều kiện, chỉ tiến. greatest giữ
    // read_seq <= delivered_seq.
    return jdbc.sql(
                "update conversation_members m set read_seq = least(:seq, c.last_seq),"
                    + " delivered_seq = greatest(m.delivered_seq, least(:seq, c.last_seq))"
                    + " from conversations c where c.id = m.conversation_id"
                    + " and m.conversation_id = :id and m.user_id = :user"
                    + " and m.read_seq < least(:seq, c.last_seq)")
            .param("id", id.value())
            .param("user", member.value())
            .param("seq", seq)
            .update()
        > 0;
  }

  @Override
  public boolean mute(ConversationId id, UserId member, boolean muted) {
    // Không qua aggregate: thiết lập riêng trên dòng của mình, không cần khoá cuộc trò chuyện.
    // Hai tab cùng bấm: điều kiện muted <> :muted nên chỉ một lần được tính là đổi.
    return jdbc.sql(
                "update conversation_members set muted = :muted"
                    + " where conversation_id = :id and user_id = :user and muted <> :muted")
            .param("id", id.value())
            .param("user", member.value())
            .param("muted", muted)
            .update()
        > 0;
  }

  @Override
  public boolean isMember(ConversationId id, UserId user) {
    return jdbc.sql(
            "select exists(select 1 from conversation_members"
                + " where conversation_id = :id and user_id = :user)")
        .param("id", id.value())
        .param("user", user.value())
        .query(Boolean.class)
        .single();
  }
}
