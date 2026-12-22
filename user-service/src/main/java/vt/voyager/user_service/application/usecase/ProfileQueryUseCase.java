package vt.voyager.user_service.application.usecase;

import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.GetMyProfileCommand;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.application.port.inbound.ProfileQueryPort;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.exception.EmailAlreadyUsedException;
import vt.voyager.user_service.domain.repository.AvatarRepository;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

@RequiredArgsConstructor
public class ProfileQueryUseCase implements ProfileQueryPort {
  private final ProfileRepository profiles;
  private final PreferenceRepository preferences;
  private final AvatarRepository avatars;

  @Override
  public ProfileResult getMyProfile(GetMyProfileCommand command) {
    UserId userId = new UserId(command.userId());
    Profile profile =
        profiles
            .findById(userId)
            .orElseGet(
                () -> {
                  profiles.createIfAbsent(
                      Profile.create(userId, command.email(), command.name()));
                  return profiles.findById(userId).orElseThrow(EmailAlreadyUsedException::new);
                });
    return ProfileResult.from(
        profile, preferences.findById(userId).orElseGet(TravelPreference::empty),
        avatars.findById(userId).orElseGet(() -> Avatar.none(userId)));
  }
}
