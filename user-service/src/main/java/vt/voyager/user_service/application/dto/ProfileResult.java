package vt.voyager.user_service.application.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.value.OwnedUsername;
import vt.voyager.user_service.domain.value.TravelPreference;

public record ProfileResult(
    UUID userId,
    String username,
    Instant usernameChangeableAt,
    String email,
    String displayName,
    String language,
    String currency,
    Map<String, Boolean> consents,
    String bio,
    String location,
    String phone,
    LocalDate birthDate,
    String visibility,
    long version,
    PreferenceResult preferences,
    boolean personalized,
    boolean inviteDismissed,
    AvatarResult avatar) {

  public static ProfileResult from(
      Profile profile,
      OwnedUsername username,
      Instant now,
      TravelPreference preference,
      Avatar avatar) {
    return new ProfileResult(
        profile.userId().value(),
        username.username().value(),
        username.changeableAt(now).orElse(null),
        profile.email(),
        profile.displayName(),
        profile.language(),
        profile.currency(),
        consentsOf(profile),
        profile.bio(),
        profile.location(),
        profile.phone(),
        profile.birthDate(),
        profile.visibility().name(),
        profile.version(),
        PreferenceResult.from(preference),
        profile.personalized(),
        profile.inviteDismissed(),
        AvatarResult.from(avatar));
  }

  /** Khoá là tên nhóm viết thường, như trong đường dẫn API. */
  public static Map<String, Boolean> consentsOf(Profile profile) {
    return profile.consents().entrySet().stream()
        .collect(
            Collectors.toMap(e -> e.getKey().name().toLowerCase(Locale.ROOT), Map.Entry::getValue));
  }
}
