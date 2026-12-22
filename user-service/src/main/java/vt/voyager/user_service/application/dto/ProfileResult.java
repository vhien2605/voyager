package vt.voyager.user_service.application.dto;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import vt.voyager.user_service.domain.aggregate.Profile;

public record ProfileResult(
    UUID userId,
    String email,
    String displayName,
    String language,
    String currency,
    Map<String, Boolean> consents,
    String bio,
    String location,
    String phone,
    LocalDate birthDate) {

  public static ProfileResult from(Profile profile) {
    Map<String, Boolean> consents =
        profile.consents().entrySet().stream()
            .collect(
                Collectors.toMap(
                    e -> e.getKey().name().toLowerCase(Locale.ROOT), Map.Entry::getValue));
    return new ProfileResult(
        profile.userId().value(),
        profile.email(),
        profile.displayName(),
        profile.language(),
        profile.currency(),
        consents,
        profile.bio(),
        profile.location(),
        profile.phone(),
        profile.birthDate());
  }
}
