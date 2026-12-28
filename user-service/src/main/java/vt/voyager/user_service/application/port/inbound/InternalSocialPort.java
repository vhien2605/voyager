package vt.voyager.user_service.application.port.inbound;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vt.voyager.user_service.application.dto.UserCopy;
import vt.voyager.user_service.application.dto.UserCopyPage;
import vt.voyager.user_service.application.dto.Circle;
import vt.voyager.user_service.application.dto.FeedProfile;
import vt.voyager.user_service.domain.value.Messageable;
import vt.voyager.user_service.application.dto.UserSummary;

/** Dữ liệu cho service nội bộ; chỉ {@link #profileVisible} xét theo góc nhìn của một User. */
public interface InternalSocialPort {

  /** Bản sao cho chỉ mục tìm người; người không còn thì vắng. Tối đa 100 mã. */
  List<UserCopy> userCopies(Collection<UUID> users);

  /** Theo mã User, sau {@code after} nếu có; tối đa 500 một trang. */
  UserCopyPage userCopyPage(UUID after, int limit);
  List<UserSummary> summaries(Collection<UUID> users);

  List<UUID> friendIds(UUID user);

  Circle circle(UUID user);

  /** {@code user} nhắn riêng được cho những ai trong {@code others}. */
  List<Messageable> messageable(UUID user, Collection<UUID> others);

  /** Chưa chọn gì: hai danh sách rỗng, đang bật cá nhân hoá. */
  FeedProfile feedProfile(UUID user);

  List<UUID> lockedIds();

  /** {@code viewer} có xem được hồ sơ đầy đủ của {@code owner} không, đúng như trang hồ sơ. */
  boolean profileVisible(UUID viewer, UUID owner);

  void purgeInvitationLog();
}
