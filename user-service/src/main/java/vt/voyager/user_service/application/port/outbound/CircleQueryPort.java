package vt.voyager.user_service.application.port.outbound;

import java.util.List;
import vt.voyager.user_service.domain.value.UserId;

/** Đọc các danh sách làm nên {@code Circle} của một người. */
public interface CircleQueryPort {
  /** Bạn bè không bị khoá. */
  List<UserId> friendsOf(UserId user);

  /** Người {@code user} theo dõi, không bị khoá, theo dõi gần nhất trước. */
  List<UserId> followedBy(UserId user, int limit);

  /** Mọi người đang chặn {@code user} hoặc bị {@code user} chặn, kể cả tài khoản bị khoá. */
  List<UserId> blockedEitherWay(UserId user);
}
