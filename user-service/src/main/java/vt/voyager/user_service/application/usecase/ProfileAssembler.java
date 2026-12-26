package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.event.UserSearchChanged;
import vt.voyager.user_service.domain.port.EventPublisherPort;
import vt.voyager.user_service.domain.repository.AvatarRepository;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.UsernameRepository;
import vt.voyager.user_service.domain.value.OwnedUsername;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;
import vt.voyager.user_service.domain.value.Username;

/** Ghép hồ sơ của chính mình từ các nguồn trong service. */
@RequiredArgsConstructor
public class ProfileAssembler {
  private final PreferenceRepository preferences;
  private final AvatarRepository avatars;
  private final UsernameRepository usernames;
  private final RandomGenerator random;
  private final Clock clock;
  private final EventPublisherPort events;

  ProfileResult assemble(Profile profile) {
    UserId userId = profile.userId();
    return ProfileResult.from(
        profile,
        usernameOf(userId),
        clock.instant(),
        preferences.findById(userId).orElseGet(TravelPreference::empty),
        avatars.findById(userId).orElseGet(() -> Avatar.none(userId)));
  }

  /** Tài khoản mới chưa có tên thì sinh; trùng tên người khác thì sinh lại. */
  OwnedUsername usernameOf(UserId userId) {
    var owned = usernames.findByUser(userId);
    while (owned.isEmpty()) {
      // Có username là lúc bắt đầu tìm ra được, kể cả hồ sơ vừa tạo ở lần đăng nhập đầu.
      if (usernames.assign(userId, Username.generate(random))) {
        events.publish(new UserSearchChanged(userId.value()));
      }
      owned = usernames.findByUser(userId);
    }
    return owned.get();
  }
}
