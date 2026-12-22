package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.PreferenceResult;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.application.dto.PutMyConsentCommand;
import vt.voyager.user_service.application.dto.PutMyPreferencesCommand;
import vt.voyager.user_service.application.dto.UpdateMyProfileCommand;
import vt.voyager.user_service.application.port.inbound.ProfileCommandPort;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.exception.ProfileNotFoundException;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.repository.AvatarRepository;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.DataGroup;
import vt.voyager.user_service.domain.value.ProfileDetails;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

@RequiredArgsConstructor
public class ProfileCommandUseCase implements ProfileCommandPort {
  private final ProfileRepository profiles;
  private final PreferenceRepository preferences;
  private final AvatarRepository avatars;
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
    return ProfileResult.from(
        updated,
        preferences.findById(userId).orElseGet(TravelPreference::empty),
        avatars.findById(userId).orElseGet(() -> Avatar.none(userId)));
  }

  @Override
  public PreferenceResult putMyPreferences(PutMyPreferencesCommand command) {
    var preference =
        TravelPreference.of(
            command.styles(),
            command.interests(),
            command.budgetMinor(),
            command.budgetCurrency());
    UserId userId = new UserId(command.userId());
    profiles.findById(userId).orElseThrow(ProfileNotFoundException::new);
    preferences.save(userId, preference);
    activities.append(userId, ActivityType.PREFERENCE_UPDATED, clock.instant());
    return PreferenceResult.from(preference);
  }

  @Override
  public Map<String, Boolean> putMyConsent(PutMyConsentCommand command) {
    DataGroup group =
        Arrays.stream(DataGroup.values())
            .filter(it -> it.name().toLowerCase(Locale.ROOT).equals(command.dataGroup()))
            .findFirst()
            .orElseThrow(() -> new InvalidFieldException("dataGroup"));
    if (command.enabled() == null) {
      throw new InvalidFieldException("enabled");
    }
    UserId userId = new UserId(command.userId());
    Profile updated =
        profiles
            .findById(userId)
            .orElseThrow(ProfileNotFoundException::new)
            .withConsent(group, command.enabled());
    profiles.update(updated);
    activities.append(userId, ActivityType.CONSENT_CHANGED, clock.instant());
    return ProfileResult.consentsOf(updated);
  }
}
