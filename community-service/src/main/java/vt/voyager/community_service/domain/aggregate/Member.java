package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import vt.voyager.community_service.domain.value.MemberRole;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Một người trong một cuộc trò chuyện; chỉ {@link Conversation} đổi nó. {@code muted} là thiết lập
 * riêng của người này, không cho người khác thấy.
 */
public class Member implements Entity<UserId> {
  private final UserId userId;
  private final boolean muted;
  private final long joinedSeq;
  private final int joinedPosition;
  private final Instant joinedAt;
  private MemberRole role;
  private long deliveredSeq;
  private long readSeq;

  private Member(
      UserId userId,
      MemberRole role,
      long deliveredSeq,
      long readSeq,
      boolean muted,
      long joinedSeq,
      int joinedPosition,
      Instant joinedAt) {
    this.userId = userId;
    this.role = role;
    this.deliveredSeq = deliveredSeq;
    this.readSeq = readSeq;
    this.muted = muted;
    this.joinedSeq = joinedSeq;
    this.joinedPosition = joinedPosition;
    this.joinedAt = joinedAt;
  }

  static Member join(
      UserId userId, MemberRole role, long joinedSeq, int joinedPosition, Instant at) {
    return new Member(userId, role, 0, 0, false, joinedSeq, joinedPosition, at);
  }

  /** Cho repository đọc lại từ kho. */
  public static Member reconstitute(
      UserId userId,
      MemberRole role,
      long deliveredSeq,
      long readSeq,
      boolean muted,
      long joinedSeq,
      int joinedPosition,
      Instant joinedAt) {
    return new Member(
        userId, role, deliveredSeq, readSeq, muted, joinedSeq, joinedPosition, joinedAt);
  }

  void promote() {
    role = MemberRole.ADMIN;
  }

  /** Đã nhận và đã xem tiến tới {@code seq}, không lùi. */
  void moveTo(long seq) {
    deliveredSeq = Math.max(deliveredSeq, seq);
    readSeq = Math.max(readSeq, seq);
  }

  @Override
  public UserId id() {
    return userId;
  }

  public UserId userId() {
    return userId;
  }

  public MemberRole role() {
    return role;
  }

  public long deliveredSeq() {
    return deliveredSeq;
  }

  public long readSeq() {
    return readSeq;
  }

  public boolean muted() {
    return muted;
  }

  public long joinedSeq() {
    return joinedSeq;
  }

  public int joinedPosition() {
    return joinedPosition;
  }

  public Instant joinedAt() {
    return joinedAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Member it && userId.equals(it.userId);
  }

  @Override
  public int hashCode() {
    return userId.hashCode();
  }
}
