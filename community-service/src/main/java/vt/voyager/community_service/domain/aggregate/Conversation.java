package vt.voyager.community_service.domain.aggregate;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.AlreadyMemberException;
import vt.voyager.community_service.domain.exception.GroupFullException;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.exception.NotGroupAdminException;
import vt.voyager.community_service.domain.exception.VersionConflictException;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.Member;
import vt.voyager.community_service.domain.value.MemberRole;
import vt.voyager.community_service.domain.value.UserId;

/** {@code members} xếp theo thứ tự vào nhóm. */
public record Conversation(
    UUID id, ConversationKind kind, String name, long version, long lastSeq, List<Member> members) {
  /** Số người nhiều nhất của một Group. */
  public static final int MAX_MEMBERS = 50;

  /** Số người chọn ít nhất khi lập nhóm: cùng người lập là 3. */
  private static final int MIN_FOUNDERS = 2;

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

  /** Chỉ Group admin đổi tên, trên đúng phiên bản đã đọc. */
  public void requireRenameBy(UserId user, long readVersion) {
    requireGroup();
    requireAdmin(user);
    if (version != readVersion) {
      throw new VersionConflictException();
    }
  }

  /** Ai cũng tự rời được; xoá người khác thì phải là Group admin. */
  public void requireRemovableBy(UserId actor, UserId target) {
    requireGroup();
    member(target);
    if (!actor.equals(target)) {
      requireAdmin(actor);
    }
  }

  /**
   * Người lên thay khi {@code leaving} rời: chỉ khi đó là Group admin, và là người vào sớm nhất còn
   * lại.
   */
  public Optional<UserId> successorOf(UserId leaving) {
    if (member(leaving).role() != MemberRole.ADMIN) {
      return Optional.empty();
    }
    return members.stream().map(Member::userId).filter(it -> !it.equals(leaving)).findFirst();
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
}
