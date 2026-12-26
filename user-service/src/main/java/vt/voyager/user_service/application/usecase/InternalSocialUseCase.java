package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.port.inbound.InternalSocialPort;
import vt.voyager.user_service.application.port.outbound.CircleQueryPort;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.application.port.outbound.PublicProfileQueryPort;
import vt.voyager.user_service.domain.repository.SocialGraphRepository;
import vt.voyager.user_service.application.dto.Circle;
import vt.voyager.user_service.application.dto.FeedProfile;
import vt.voyager.user_service.application.port.outbound.AccountDirectoryPort;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.InvitationQuota;
import vt.voyager.user_service.domain.value.Messageable;
import vt.voyager.user_service.domain.value.UserId;
import vt.voyager.user_service.application.dto.UserSummary;

@RequiredArgsConstructor
public class InternalSocialUseCase implements InternalSocialPort {
  private static final int MAX_IDS = 100;

  private final PublicProfileQueryPort people;
  private final SocialGraphRepository graph;
  private final CircleQueryPort circles;
  private final ProfileRepository profiles;
  private final PreferenceRepository preferences;
  private final AccountDirectoryPort accounts;
  private final Clock clock;

  @Override
  public List<UserSummary> summaries(Collection<UUID> users) {
    return people.summaries(limited(users));
  }

  @Override
  public List<UUID> friendIds(UUID user) {
    return circles.friendsOf(new UserId(user)).stream().map(UserId::value).toList();
  }

  @Override
  public Circle circle(UUID user) {
    var id = new UserId(user);
    var friends = circles.friendsOf(id);
    var following = circles.followedBy(id, Circle.MAX_FOLLOWING);
    // Đọc chặn sau cùng: lệnh chặn xen giữa các câu đọc vẫn có mặt, mà chặn thì thắng mọi quan hệ.
    return new Circle(friends, following, circles.blockedEitherWay(id));
  }

  @Override
  public List<Messageable> messageable(UUID user, Collection<UUID> others) {
    return graph.messageable(new UserId(user), limited(others));
  }

  @Override
  public FeedProfile feedProfile(UUID user) {
    var id = new UserId(user);
    var preference = preferences.findById(id).orElseGet(TravelPreference::empty);
    return new FeedProfile(
        preference.interests().stream().map(Enum::name).toList(),
        preference.styles().stream().map(Enum::name).toList(),
        profiles.findById(id).map(Profile::personalized).orElse(true));
  }

  @Override
  public List<UUID> lockedIds() {
    return accounts.lockedIds().stream().map(UserId::value).toList();
  }

  @Override
  public void purgeInvitationLog() {
    graph.purgeSentLog(clock.instant().minus(InvitationQuota.KEEP_LOG));
  }

  private static List<UserId> limited(Collection<UUID> users) {
    // "ids=," hay "ids=<uuid>," để lại phần tử null.
    if (users.size() > MAX_IDS || users.stream().anyMatch(Objects::isNull)) {
      throw new InvalidFieldException("ids");
    }
    return users.stream().map(UserId::new).toList();
  }
}
