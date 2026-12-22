package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.application.dto.UpdateMyProfileCommand;
import vt.voyager.user_service.application.port.inbound.ProfileCommandPort;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.exception.ProfileNotFoundException;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.ProfileDetails;
import vt.voyager.user_service.domain.value.UserId;

@RequiredArgsConstructor
public class ProfileCommandUseCase implements ProfileCommandPort {
  private final ProfileRepository profiles;
  private final ActivityRepository activities;
  private final Clock clock;

  @Override
  public ProfileResult updateMyProfile(UpdateMyProfileCommand command) {
    var details =
        new ProfileDetails(
            command.displayName(),
            command.bio(),
            command.location(),
            command.phone(),
            command.birthDate(),
            command.language(),
            command.currency());
    details.requireBornBefore(LocalDate.now(clock));
    UserId userId = new UserId(command.userId());
    Profile updated =
        profiles
            .findById(userId)
            .orElseThrow(ProfileNotFoundException::new)
            .withDetails(details);
    profiles.update(updated);
    activities.append(userId, ActivityType.PROFILE_UPDATED, clock.instant());
    return ProfileResult.from(updated);
  }
}
