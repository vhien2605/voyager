package vt.voyager.user_service.application.port.inbound;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vt.voyager.user_service.application.dto.Circle;
import vt.voyager.user_service.application.dto.FeedProfile;
import vt.voyager.user_service.domain.value.Messageable;
import vt.voyager.user_service.application.dto.UserSummary;

/** Dữ liệu cho service nội bộ, không theo góc nhìn của một User nào. */
public interface InternalSocialPort {
  List<UserSummary> summaries(Collection<UUID> users);

  List<UUID> friendIds(UUID user);

  Circle circle(UUID user);

  /** {@code user} nhắn riêng được cho những ai trong {@code others}. */
  List<Messageable> messageable(UUID user, Collection<UUID> others);

  /** Chưa chọn gì: hai danh sách rỗng, đang bật cá nhân hoá. */
  FeedProfile feedProfile(UUID user);

  List<UUID> lockedIds();

  void purgeInvitationLog();
}
