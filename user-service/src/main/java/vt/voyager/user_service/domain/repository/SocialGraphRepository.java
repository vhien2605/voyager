package vt.voyager.user_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import vt.voyager.user_service.domain.aggregate.Friendship;
import vt.voyager.user_service.domain.value.Messageable;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.UserId;

/** Gọi sau khi đã giữ khoá của cặp. */
public interface SocialGraphRepository extends Repository<Friendship> {
  Optional<Friendship> find(UserId one, UserId other);

  /** Khoá người gửi rồi trả thời điểm các lời mời từ {@code since}, mới nhất trước. */
  List<Instant> lockSentSince(UserId sender, Instant since);

  /** Lưu lời mời và tính vào hạn mức của người gửi. */
  void request(Friendship request, Instant at);

  /** Thành bạn và theo dõi nhau. */
  void befriend(Friendship accepted, Instant at);

  void delete(Friendship friendship);

  /** Trả false nếu đang theo dõi sẵn. */
  boolean follow(UserId follower, UserId followee, Instant at);

  void unfollow(UserId follower, UserId followee);

  /** Bạn bè không bị khoá. */
  List<UserId> friendsOf(UserId user);

  /** Người {@code user} theo dõi, không bị khoá, theo dõi gần nhất trước. */
  List<UserId> followedBy(UserId user, int limit);

  /** Mọi người đang chặn {@code user} hoặc bị {@code user} chặn, kể cả tài khoản bị khoá. */
  List<UserId> blockedEitherWay(UserId user);

  /** Một câu trả lời cho mỗi id khác nhau, id lạ cũng có; đọc trong một snapshot. */
  List<Messageable> messageable(UserId user, Collection<UserId> others);

  /** Xoá nhật ký đếm lời mời cũ hơn {@code before} của mọi người. */
  void purgeSentLog(Instant before);

  void unfollowBothWays(UserId one, UserId other);

  /** Trả false nếu đã chặn sẵn. */
  boolean block(UserId blocker, UserId blocked, Instant at);

  /** Chỉ bỏ chiều chặn của {@code blocker}. */
  void unblock(UserId blocker, UserId blocked);

  /** Đọc mức riêng tư và giữ nó không đổi tới hết giao dịch. */
  ProfileVisibility lockVisibility(UserId user);

  /** Gọi sau khi đã đổi mức riêng tư, tức là đang giữ dòng của {@code followee}. */
  void dropFollowersWhoAreNotFriends(UserId followee);
}
