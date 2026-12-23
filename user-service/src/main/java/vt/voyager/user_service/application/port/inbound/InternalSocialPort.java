package vt.voyager.user_service.application.port.inbound;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vt.voyager.user_service.domain.value.UserSummary;

/** Dữ liệu cho service nội bộ, không theo góc nhìn của một User nào. */
public interface InternalSocialPort {
  List<UserSummary> summaries(Collection<UUID> users);

  List<UUID> friendIds(UUID user);

  void purgeInvitationLog();
}
