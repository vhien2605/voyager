package vt.voyager.user_service.application.usecase;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.PublicProfileResult;
import vt.voyager.user_service.application.port.inbound.PublicProfilePort;
import vt.voyager.user_service.domain.exception.UserNotFoundException;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.PublicProfileRepository;
import vt.voyager.user_service.domain.value.PublicProfile;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

@RequiredArgsConstructor
public class PublicProfileUseCase implements PublicProfilePort {
  private final PublicProfileRepository people;
  private final PreferenceRepository preferences;

  @Override
  public PublicProfileResult view(UUID viewer, UUID target) {
    return show(people.findById(new UserId(viewer), new UserId(target)));
  }

  @Override
  public PublicProfileResult viewByUsername(UUID viewer, String username) {
    return show(people.findByUsername(new UserId(viewer), username.toLowerCase(Locale.ROOT)));
  }

  private PublicProfileResult show(Optional<PublicProfile> found) {
    PublicProfile profile = found.orElseThrow(UserNotFoundException::new);
    return profile.detailsVisible()
        ? PublicProfileResult.full(
            profile, preferences.findById(profile.userId()).orElseGet(TravelPreference::empty))
        : PublicProfileResult.summary(profile);
  }
}
