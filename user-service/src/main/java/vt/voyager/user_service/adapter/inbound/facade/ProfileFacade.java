package vt.voyager.user_service.adapter.inbound.facade;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.PreferenceRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.UpdateProfileRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AvatarResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.MyPreferencesResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PreferenceResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.ProfileResponse;
import vt.voyager.user_service.application.dto.ChangeUsernameCommand;
import vt.voyager.user_service.application.dto.ChangeVisibilityCommand;
import vt.voyager.user_service.application.dto.GetMyProfileCommand;
import vt.voyager.user_service.application.dto.PreferenceResult;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.application.dto.PutMyConsentCommand;
import vt.voyager.user_service.application.dto.PutMyPreferencesCommand;
import vt.voyager.user_service.application.dto.SyncEmailCommand;
import vt.voyager.user_service.application.dto.UpdateMyProfileCommand;
import vt.voyager.user_service.application.port.inbound.EmailSyncPort;
import vt.voyager.user_service.application.port.inbound.ProfileCommandPort;
import vt.voyager.user_service.application.port.inbound.ProfileQueryPort;

@Component
@RequiredArgsConstructor
public class ProfileFacade {
  private final ProfileQueryPort profiles;
  private final ProfileCommandPort commands;
  private final EmailSyncPort emails;

  /** Không @Transactional: có thể phải gọi Keycloak. */
  public String syncMyEmail(UUID userId, String email) {
    return emails.syncEmail(new SyncEmailCommand(userId, email));
  }

  @Transactional
  public ProfileResponse getMyProfile(UUID userId, String email, String name) {
    return toResponse(
        profiles.getMyProfile(new GetMyProfileCommand(userId, email, name)));
  }

  @Transactional
  public ProfileResponse updateMyProfile(UUID userId, UpdateProfileRequest request) {
    return toResponse(
        commands.updateMyProfile(
            new UpdateMyProfileCommand(
                userId,
                request.displayName(),
                request.bio(),
                request.location(),
                request.phone(),
                request.birthDate(),
                request.language(),
                request.currency(),
                request.version())));
  }

  @Transactional
  public ProfileResponse changeMyUsername(UUID userId, String username) {
    return toResponse(commands.changeMyUsername(new ChangeUsernameCommand(userId, username)));
  }

  @Transactional
  public ProfileResponse changeMyVisibility(UUID userId, String visibility) {
    return toResponse(
        commands.changeMyVisibility(new ChangeVisibilityCommand(userId, visibility)));
  }

  @Transactional
  public PreferenceResponse putMyPreferences(UUID userId, PreferenceRequest request) {
    return toResponse(
        commands.putMyPreferences(
            new PutMyPreferencesCommand(
                userId,
                request.styles(),
                request.interests(),
                request.budgetMinor(),
                request.budgetCurrency())));
  }

  @Transactional
  public PreferenceResponse putMyInterests(UUID userId, List<String> interests) {
    return toResponse(commands.putMyInterests(userId, interests));
  }

  @Transactional
  public void changeMyPersonalization(UUID userId, Boolean enabled) {
    commands.changeMyPersonalization(userId, enabled);
  }

  @Transactional
  public void dismissMyInvite(UUID userId, Boolean dismissed) {
    commands.dismissMyInvite(userId, dismissed);
  }

  @Transactional
  public Map<String, Boolean> putMyConsent(UUID userId, String dataGroup, Boolean enabled) {
    return commands.putMyConsent(new PutMyConsentCommand(userId, dataGroup, enabled));
  }

  private static ProfileResponse toResponse(ProfileResult result) {
    return new ProfileResponse(
        result.userId(),
        result.username(),
        result.usernameChangeableAt(),
        result.email(),
        result.displayName(),
        result.language(),
        result.currency(),
        result.consents(),
        result.bio(),
        result.location(),
        result.phone(),
        result.birthDate(),
        result.visibility(),
        result.version(),
        new MyPreferencesResponse(
            result.preferences().styles(),
            result.preferences().interests(),
            result.preferences().budgetMinor(),
            result.preferences().budgetCurrency(),
            result.personalized(),
            result.inviteDismissed()),
        new AvatarResponse(
            result.avatar().status(),
            result.avatar().url512(),
            result.avatar().url128(),
            result.avatar().error()));
  }

  private static PreferenceResponse toResponse(PreferenceResult result) {
    return new PreferenceResponse(
        result.styles(), result.interests(), result.budgetMinor(), result.budgetCurrency());
  }
}
