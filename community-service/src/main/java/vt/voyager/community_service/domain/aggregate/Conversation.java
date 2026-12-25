package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.AlreadyMemberException;
import vt.voyager.community_service.domain.exception.GroupFullException;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.exception.NotGroupAdminException;
import vt.voyager.community_service.domain.exception.VersionConflictException;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.GroupName;
import vt.voyager.community_service.domain.value.MemberRole;
import vt.voyager.community_service.domain.value.MessageId;
import vt.voyager.community_service.domain.value.SystemLine;
import vt.voyager.community_service.domain.value.UserId;

/**
 * {@code members} xếp theo thứ tự vào nhóm. Nhớ ai mới vào, dòng của ai đã đổi và ai đã rời, để
 * repository chỉ ghi đúng những dòng đó.
 */
public class Conversation implements Aggregate<ConversationId> {
  /** Số người nhiều nhất của một Group. */
  public static final int MAX_MEMBERS = 50;

  /** Số người chọn ít nhất khi lập nhóm: cùng người lập là 3. */
  private static final int MIN_FOUNDERS = 2;

  private final ConversationId id;
  private final ConversationKind kind;
  private final List<Member> members;
  private final Set<UserId> joined = new LinkedHashSet<>();
  private final Set<UserId> changed = new LinkedHashSet<>();
  private final Set<UserId> left = new LinkedHashSet<>();
  private String name;
  private long version;
  private long lastSeq;
  private Instant lastMessageAt;

  private Conversation(
      ConversationId id,
      ConversationKind kind,
      String name,
      long version,
      long lastSeq,
      Instant lastMessageAt,
      List<Member> members) {
    this.id = id;
    this.kind = kind;
    this.name = name;
    this.version = version;
    this.lastSeq = lastSeq;
    this.lastMessageAt = lastMessageAt;
    this.members = new ArrayList<>(members);
  }

  /** Cuộc trò chuyện riêng mới của hai người. */
  public static Conversation direct(ConversationId id, UserId one, UserId other, Instant now) {
    var conversation =
        new Conversation(id, ConversationKind.DIRECT, null, 0, 0, null, List.of());
    conversation.join(Member.join(one, MemberRole.MEMBER, 0, 0, now));
    conversation.join(Member.join(other, MemberRole.MEMBER, 0, 0, now));
    return conversation;
  }

  /** Nhóm mới: người lập làm Group admin, mọi người vào ở tin số 1, người lập đứng đầu. */
  public static Conversation group(
      ConversationId id, GroupName name, UserId creator, List<UserId> founders, Instant now) {
    var group =
        new Conversation(id, ConversationKind.GROUP, name.value(), 0, 0, null, List.of());
    group.join(Member.join(creator, MemberRole.ADMIN, 1, 1, now));
    for (var founder : founders) {
      group.join(Member.join(founder, MemberRole.MEMBER, 1, group.members.size() + 1, now));
    }
    return group;
  }

  /** Cho repository đọc lại từ kho. */
  public static Conversation reconstitute(
      ConversationId id,
      ConversationKind kind,
      String name,
      long version,
      long lastSeq,
      Instant lastMessageAt,
      List<Member> members) {
    return new Conversation(id, kind, name, version, lastSeq, lastMessageAt, members);
  }

  private void join(Member member) {
    members.add(member);
    joined.add(member.userId());
  }

  /** Những người được chọn để lập nhóm, không kể người lập. */
  public static List<UserId> founders(UserId creator, List<UUID> memberIds) {
    var chosen = chosen(memberIds, MIN_FOUNDERS, "memberIds");
    if (chosen.contains(creator)) {
      throw new InvalidFieldException("memberIds");
    }
    return chosen;
  }

  /** Những người được chọn để thêm vào nhóm. */
  public static List<UserId> newcomers(List<UUID> userIds) {
    return chosen(userIds, 1, "userIds");
  }

  private static List<UserId> chosen(List<UUID> ids, int min, String field) {
    if (ids == null
        || ids.size() < min
        || ids.size() > MAX_MEMBERS - 1
        || ids.stream().anyMatch(Objects::isNull)
        || ids.stream().distinct().count() != ids.size()) {
      throw new InvalidFieldException(field);
    }
    return ids.stream().map(UserId::new).toList();
  }

  public static void requireTwoPeople(UserId me, UserId other) {
    if (me.equals(other)) {
      throw new InvalidFieldException("userId");
    }
  }

  /** Người ngoài nhận đúng lỗi của cuộc trò chuyện không tồn tại. */
  public Member member(UserId user) {
    return members.stream()
        .filter(it -> it.userId().equals(user))
        .findFirst()
        .orElseThrow(NotFoundException::new);
  }

  public boolean has(UserId user) {
    return members.stream().anyMatch(it -> it.userId().equals(user));
  }

  /** Thao tác của nhóm không làm được trên cuộc trò chuyện riêng. */
  public void requireGroup() {
    if (kind != ConversationKind.GROUP) {
      throw new InvalidFieldException("id");
    }
  }

  private void requireAdmin(UserId user) {
    if (member(user).role() != MemberRole.ADMIN) {
      throw new NotGroupAdminException();
    }
  }

  /** Thành viên nào cũng thêm được; được cả hoặc không ai. */
  public void requireRoomFor(List<UserId> newcomers) {
    requireGroup();
    var already = newcomers.stream().filter(this::has).toList();
    if (!already.isEmpty()) {
      throw new AlreadyMemberException(already.stream().map(UserId::value).toList());
    }
    if (members.size() + newcomers.size() > MAX_MEMBERS) {
      throw new GroupFullException();
    }
  }

  /** Chỉ Group admin đổi tên, trên đúng phiên bản đã đọc; {@code false} khi tên không đổi. */
  public boolean rename(UserId actor, GroupName newName, long readVersion) {
    requireGroup();
    requireAdmin(actor);
    if (version != readVersion) {
      throw new VersionConflictException();
    }
    if (newName.value().equals(name)) {
      return false;
    }
    name = newName.value();
    version++;
    return true;
  }

  /** Người mới vào ở tin kế tiếp, theo thứ tự đã chọn. */
  public void add(UserId actor, List<UserId> newcomers, Instant now) {
    member(actor);
    requireRoomFor(newcomers);
    int position = 1;
    for (var newcomer : newcomers) {
      join(Member.join(newcomer, MemberRole.MEMBER, nextSeq(), position++, now));
    }
  }

  /**
   * Ai cũng tự rời được; xoá người khác thì phải là Group admin. Group admin rời thì người vào sớm
   * nhất còn lại lên thay; trả người đó.
   */
  public Optional<UserId> remove(UserId actor, UserId target) {
    requireGroup();
    var leaving = member(target);
    if (!actor.equals(target)) {
      requireAdmin(actor);
    }
    members.remove(leaving);
    left.add(target);
    if (leaving.role() != MemberRole.ADMIN || members.isEmpty()) {
      return Optional.empty();
    }
    var successor = members.getFirst();
    successor.promote();
    changed.add(successor.userId());
    return Optional.of(successor.userId());
  }

  /** Tin của người dùng: cấp số kế tiếp. Chỉ đúng khi dòng conversations đang bị khoá. */
  public Message write(
      UserId sender, UUID clientMessageId, String text, Long replyTo, Instant at) {
    return write(sender, clientMessageId, text, replyTo, null, at);
  }

  /** Như trên, tin mang một bài. */
  public Message write(
      UserId sender,
      UUID clientMessageId,
      String text,
      Long replyTo,
      UUID sharedPostId,
      Instant at) {
    var message =
        Message.text(
            new MessageId(id, nextSeq()),
            sender,
            clientMessageId,
            text,
            replyTo,
            sharedPostId,
            at);
    record(message);
    return message;
  }

  /** System line: như {@link #write}; người làm có thể không còn trong nhóm. */
  public Message writeLine(UserId actor, SystemLine line, Instant at) {
    var message = Message.line(new MessageId(id, nextSeq()), actor, line, at);
    record(message);
    return message;
  }

  /** Người gửi còn trong cuộc thì coi như đã nhận và đã xem tin của mình. */
  private void record(Message message) {
    lastSeq = message.id().seq();
    lastMessageAt = message.sentAt();
    members.stream()
        .filter(it -> it.userId().equals(message.sender()))
        .forEach(
            it -> {
              it.moveTo(lastSeq);
              changed.add(it.userId());
            });
  }

  /** Mọi thành viên, là người nhận tín hiệu của cuộc trò chuyện. */
  public List<UUID> memberIds() {
    return members.stream().map(it -> it.userId().value()).toList();
  }

  /** Người còn lại của cuộc trò chuyện riêng. */
  public UserId peerOf(UserId me) {
    return members.stream()
        .map(Member::userId)
        .filter(it -> !it.equals(me))
        .findFirst()
        .orElseThrow(NotFoundException::new);
  }

  /** Số của tin kế tiếp: liền nhau, không hở. Chỉ đúng khi dòng này đang bị khoá. */
  public long nextSeq() {
    return lastSeq + 1;
  }

  @Override
  public ConversationId id() {
    return id;
  }

  public ConversationKind kind() {
    return kind;
  }

  public String name() {
    return name;
  }

  public long version() {
    return version;
  }

  public long lastSeq() {
    return lastSeq;
  }

  public Instant lastMessageAt() {
    return lastMessageAt;
  }

  public List<Member> members() {
    return List.copyOf(members);
  }

  /** Người mới vào, chưa có dòng trong kho. */
  public List<Member> joined() {
    return members.stream().filter(it -> joined.contains(it.userId())).toList();
  }

  /** Người đã có dòng, dòng đó vừa đổi. */
  public List<Member> changed() {
    return members.stream()
        .filter(it -> changed.contains(it.userId()) && !joined.contains(it.userId()))
        .toList();
  }

  public List<UserId> left() {
    return List.copyOf(left);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Conversation it && id.equals(it.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
