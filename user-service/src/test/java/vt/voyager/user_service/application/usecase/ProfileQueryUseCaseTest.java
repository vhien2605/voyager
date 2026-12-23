package vt.voyager.user_service.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.user_service.application.dto.GetMyProfileCommand;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.repository.AvatarRepository;
import vt.voyager.user_service.domain.exception.EmailAlreadyUsedException;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

class ProfileQueryUseCaseTest {
  private final Map<UserId, Profile> store = new HashMap<>();
  private final ProfileRepository repository =
      new ProfileRepository() {
        @Override
        public void update(Profile profile) {}

        @Override
        public Optional<Profile> findById(UserId id) {
          return Optional.ofNullable(store.get(id));
        }

        @Override
        public void createIfAbsent(Profile profile) {
          if (store.values().stream().noneMatch(p -> p.email().equals(profile.email()))) {
            store.putIfAbsent(profile.userId(), profile);
          }
        }
      };
  private final ProfileQueryUseCase useCase = new ProfileQueryUseCase(repository, noPreferences(), noAvatars());

  @Test
  void anEmailOwnedByAnotherUserIsRefused() {
    useCase.getMyProfile(new GetMyProfileCommand(UUID.randomUUID(), "an@example.test", "An"));

    assertThatThrownBy(
            () ->
                useCase.getMyProfile(
                    new GetMyProfileCommand(UUID.randomUUID(), "an@example.test", "B")))
        .isInstanceOf(EmailAlreadyUsedException.class);
  }

  @Test
  void createsTheProfileOnTheFirstCallOnly() {
    UUID user = UUID.randomUUID();

    var first = useCase.getMyProfile(new GetMyProfileCommand(user, "an@example.test", "An"));
    var second = useCase.getMyProfile(new GetMyProfileCommand(user, "doi@example.test", "Khac"));

    assertThat(store).hasSize(1);
    assertThat(second).isEqualTo(first);
    assertThat(first.consents()).containsEntry("budget", true).hasSize(4);
  }

  private static PreferenceRepository noPreferences() {
    return new PreferenceRepository() {
      @Override
      public Optional<TravelPreference> findById(UserId userId) {
        return Optional.empty();
      }

      @Override
      public void save(UserId userId, TravelPreference preference) {}
    };
  }

  private static AvatarRepository noAvatars() {
    return new AvatarRepository() {
      @Override
      public Optional<Avatar> findById(UserId userId) {
        return Optional.empty();
      }

      @Override
      public void save(Avatar avatar) {}
    };
  }
}
