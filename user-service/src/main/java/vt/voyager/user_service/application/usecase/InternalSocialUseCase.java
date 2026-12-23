package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.port.inbound.InternalSocialPort;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.repository.PublicProfileRepository;
import vt.voyager.user_service.domain.repository.SocialGraphRepository;
import vt.voyager.user_service.domain.value.UserId;
import vt.voyager.user_service.domain.value.UserSummary;

@RequiredArgsConstructor
public class InternalSocialUseCase implements InternalSocialPort {
  private static final int MAX_IDS = 100;

  /** Hạn mức chỉ đếm 24 giờ gần nhất, giữ gấp đôi cho chắc. */
  private static final Duration KEEP_LOG = Duration.ofHours(48);

  private final PublicProfileRepository people;
  private final SocialGraphRepository graph;
  private final Clock clock;

  @Override
  public List<UserSummary> summaries(Collection<UUID> users) {
    if (users.size() > MAX_IDS) {
      throw new InvalidFieldException("ids");
    }
    return people.summaries(users.stream().map(UserId::new).toList());
  }

  @Override
  public List<UUID> friendIds(UUID user) {
    return graph.friendsOf(new UserId(user)).stream().map(UserId::value).toList();
  }

  @Override
  public void purgeInvitationLog() {
    graph.purgeSentLog(clock.instant().minus(KEEP_LOG));
  }
}
