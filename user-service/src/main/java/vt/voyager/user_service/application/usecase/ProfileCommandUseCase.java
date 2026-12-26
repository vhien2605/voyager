package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.ChangeUsernameCommand;
import vt.voyager.user_service.application.dto.ChangeVisibilityCommand;
import vt.voyager.user_service.application.dto.PreferenceResult;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.application.dto.PutMyConsentCommand;
import vt.voyager.user_service.application.dto.PutMyPreferencesCommand;
import vt.voyager.user_service.application.dto.UpdateMyProfileCommand;
import vt.voyager.user_service.application.port.inbound.ProfileCommandPort;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.event.UserSearchChanged;
import vt.voyager.user_service.domain.port.EventPublisherPort;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.exception.ProfileNotFoundException;
import vt.voyager.user_service.domain.exception.UsernameTakenException;
import vt.voyager.user_service.domain.exception.VersionConflictException;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.repository.SocialGraphRepository;
import vt.voyager.user_service.domain.repository.UsernameRepository;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.DataGroup;
import vt.voyager.user_service.domain.value.OwnedUsername;
import vt.voyager.user_service.domain.value.ProfileDetails;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;
import vt.voyager.user_service.domain.value.Username;

@RequiredArgsConstructor
public class ProfileCommandUseCase implements ProfileCommandPort {
  private final ProfileRepository profiles;
  private final PreferenceRepository preferences;
  private final UsernameRepository usernames;
  private final SocialGraphRepository graph;
  private final ProfileAssembler assembler;
  private final ActivityRepository activities;
  private final Clock clock;
  private final EventPublisherPort events;

  @Override
  public ProfileResult updateMyProfile(UpdateMyProfileCommand command) {
    if (command.version() == null) {
      throw new InvalidFieldException("version");
    }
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
    Profile current = profiles.findById(userId).orElseThrow(ProfileNotFoundException::new);
    if (current.version() != command.version()) {
      throw new VersionConflictException();
    }
    Profile updated = profiles.update(current.withDetails(details));
    if (!updated.displayName().equals(current.displayName())) {
      events.publish(new UserSearchChanged(userId.value()));
    }
    activities.append(userId, ActivityType.PROFILE_UPDATED, clock.instant());
    return assembler.assemble(updated);
  }

  @Override
  public ProfileResult changeMyUsername(ChangeUsernameCommand command) {
    Username wanted = Username.of(command.username());
    UserId userId = new UserId(command.userId());
    Instant now = clock.instant();
    Profile profile = profiles.findById(userId).orElseThrow(ProfileNotFoundException::new);
    assembler.usernameOf(userId);
    OwnedUsername owned = usernames.lockByUser(userId).orElseThrow();
    if (owned.username().key().equals(wanted.key())) {
      usernames.restyle(userId, wanted);
      return assembler.assemble(profile);
    }
    owned.requireChangeable(now);
    if (!usernames.replace(
        userId, owned.username(), wanted, now, now.plus(OwnedUsername.HOLD))) {
      throw new UsernameTakenException();
    }
    events.publish(new UserSearchChanged(userId.value()));
    activities.append(userId, ActivityType.USERNAME_CHANGED, now);
    return assembler.assemble(profile);
  }

  @Override
  public ProfileResult changeMyVisibility(ChangeVisibilityCommand command) {
    ProfileVisibility wanted =
        Arrays.stream(ProfileVisibility.values())
            .filter(it -> it.name().equals(command.visibility()))
            .findFirst()
            .orElseThrow(() -> new InvalidFieldException("visibility"));
    UserId userId = new UserId(command.userId());
    // Ghi trước, đọc sau: câu trả về phải thấy mức vừa đổi.
    if (profiles.changeVisibility(userId, wanted)) {
      activities.append(userId, ActivityType.VISIBILITY_CHANGED, clock.instant());
      if (wanted != ProfileVisibility.MEMBERS) {
        graph.dropFollowersWhoAreNotFriends(userId);
      }
    }
    return assembler.assemble(
        profiles.findById(userId).orElseThrow(ProfileNotFoundException::new));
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
  public PreferenceResult putMyInterests(UUID id, List<String> interests) {
    var wanted = TravelPreference.of(List.of(), interests, null, null).interests();
    UserId userId = existing(id);
    preferences.saveInterests(userId, wanted);
    // N10: đã lưu thì thẻ mời không hiện lại. Cùng dòng user_preferences đã khoá ở trên.
    profiles.dismissInvite(userId);
    activities.append(userId, ActivityType.PREFERENCE_UPDATED, clock.instant());
    return PreferenceResult.from(preferences.findById(userId).orElseThrow());
  }

  @Override
  public void changeMyPersonalization(UUID id, Boolean enabled) {
    if (enabled == null) {
      throw new InvalidFieldException("enabled");
    }
    profiles.changePersonalized(existing(id), enabled);
  }

  @Override
  public void dismissMyInvite(UUID id, Boolean dismissed) {
    if (!Boolean.TRUE.equals(dismissed)) {
      throw new InvalidFieldException("dismissed");
    }
    profiles.dismissInvite(existing(id));
  }

  private UserId existing(UUID id) {
    UserId userId = new UserId(id);
    profiles.findById(userId).orElseThrow(ProfileNotFoundException::new);
    return userId;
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
