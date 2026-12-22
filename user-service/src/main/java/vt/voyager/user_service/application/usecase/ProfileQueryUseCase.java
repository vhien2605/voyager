package vt.voyager.user_service.application.usecase;

import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import vt.voyager.user_service.application.dto.GetMyProfileCommand;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.application.port.inbound.ProfileQueryPort;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.exception.EmailAlreadyUsedException;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.UserId;

public class ProfileQueryUseCase implements ProfileQueryPort {
  private final ProfileRepository profiles;

  public ProfileQueryUseCase(ProfileRepository profiles) {
    this.profiles = profiles;
  }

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
    return toResult(profile);
  }

  private static ProfileResult toResult(Profile profile) {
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
        consents);
  }
}
