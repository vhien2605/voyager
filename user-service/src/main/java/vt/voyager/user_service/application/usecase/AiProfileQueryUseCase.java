package vt.voyager.user_service.application.usecase;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.AiProfileResult;
import vt.voyager.user_service.application.port.inbound.AiProfileQueryPort;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.exception.ProfileNotFoundException;
import vt.voyager.user_service.application.port.outbound.ActivityQueryPort;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.DataGroup;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

/** R10, R11: chỉ trả nhóm đang được cấp tại đúng thời điểm đọc. */
@RequiredArgsConstructor
public class AiProfileQueryUseCase implements AiProfileQueryPort {
  private static final int RECENT = 20;

  private final ProfileRepository profiles;
  private final PreferenceRepository preferences;
  private final ActivityQueryPort activities;

  @Override
  public AiProfileResult getProfileForAi(UUID id) {
    UserId userId = new UserId(id);
    Profile profile = profiles.findById(userId).orElseThrow(ProfileNotFoundException::new);
    TravelPreference preference =
        preferences.findById(userId).orElseGet(TravelPreference::empty);
    return new AiProfileResult(
        id,
        profile.grants(DataGroup.PROFILE)
            ? new AiProfileResult.Basics(
                profile.displayName(),
                profile.bio(),
                profile.location(),
                profile.language(),
                profile.currency())
            : null,
        profile.grants(DataGroup.INTERESTS)
            ? new AiProfileResult.Interests(
                preference.styles().stream().map(Enum::name).toList(),
                preference.interests().stream().map(Enum::name).toList())
            : null,
        profile.grants(DataGroup.BUDGET)
            ? new AiProfileResult.Budget(preference.budgetMinor(), preference.budgetCurrency())
            : null,
        profile.grants(DataGroup.ACTIVITY)
            ? activities.latest(userId, RECENT).stream()
                .map(it -> new AiProfileResult.Activity(it.type().name(), it.occurredAt()))
                .toList()
            : null);
  }
}
