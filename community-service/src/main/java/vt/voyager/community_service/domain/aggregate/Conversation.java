package vt.voyager.community_service.domain.aggregate;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.Member;
import vt.voyager.community_service.domain.value.UserId;

public record Conversation(
    UUID id, ConversationKind kind, String name, long version, long lastSeq, List<Member> members) {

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
