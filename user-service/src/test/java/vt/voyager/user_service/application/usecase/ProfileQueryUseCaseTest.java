package vt.voyager.user_service.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.user_service.application.dto.GetMyProfileCommand;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.repository.AvatarRepository;
import vt.voyager.user_service.domain.exception.EmailAlreadyUsedException;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.repository.UsernameRepository;
import vt.voyager.user_service.domain.value.EmailChange;
import vt.voyager.user_service.domain.value.Interest;
import vt.voyager.user_service.domain.value.OwnedUsername;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;
import vt.voyager.user_service.domain.value.Username;

class ProfileQueryUseCaseTest {
  private final Map<UserId, Profile> store = new HashMap<>();
  private final ProfileRepository repository =
      new ProfileRepository() {
        @Override
        public Profile update(Profile profile) {
          return profile;
        }

        @Override
        public boolean changeVisibility(UserId id, ProfileVisibility visibility) {
          return false;
        }

        @Override
        public void changePersonalized(UserId id, boolean personalized) {}

        @Override
        public void dismissInvite(UserId id) {}

        @Override
        public Optional<Profile> findById(UserId id) {
          return Optional.ofNullable(store.get(id));
        }

        @Override
        public Optional<String> findEmail(UserId id) {
          return findById(id).map(Profile::email);
        }

        @Override
        public Optional<UserId> findUserIdByEmail(String email) {
          return store.values().stream()
              .filter(p -> p.email().equals(email))
              .map(Profile::userId)
              .findFirst();
        }

        @Override
        public boolean changeEmails(List<EmailChange> changes) {
          return false;
        }

        @Override
        public void createIfAbsent(Profile profile) {
          if (store.values().stream().noneMatch(p -> p.email().equals(profile.email()))) {
            store.putIfAbsent(profile.userId(), profile);
          }
        }
      };
  private final List<String> tried = new ArrayList<>();
  private int takenNames;
  private final UsernameRepository usernames =
      new UsernameRepository() {
        private final Map<UserId, OwnedUsername> names = new HashMap<>();

        @Override
        public Optional<OwnedUsername> findByUser(UserId userId) {
          return Optional.ofNullable(names.get(userId));
        }

        @Override
        public Optional<OwnedUsername> lockByUser(UserId userId) {
          return findByUser(userId);
        }

        @Override
        public boolean assign(UserId userId, Username username) {
          tried.add(username.value());
          if (takenNames-- > 0) {
            return false;
          }
          names.put(userId, new OwnedUsername(username, null));
          return true;
        }

        @Override
        public void restyle(UserId userId, Username username) {}

        @Override
        public boolean replace(
            UserId userId, Username current, Username wanted, Instant now, Instant heldUntil) {
          return false;
        }
      };
  private final ProfileQueryUseCase useCase =
      new ProfileQueryUseCase(
          repository,
          new ProfileAssembler(
              noPreferences(), noAvatars(), usernames, new Random(1), Clock.systemUTC(),
              event -> {}));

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

  @Test
  void anotherNameIsGeneratedWhenTheFirstOneIsTaken() {
    takenNames = 2;

    var profile =
        useCase.getMyProfile(new GetMyProfileCommand(UUID.randomUUID(), "an@example.test", "An"));

    assertThat(tried).hasSize(3).doesNotHaveDuplicates();
    assertThat(profile.username()).isEqualTo(tried.getLast());
  }

  private static PreferenceRepository noPreferences() {
    return new PreferenceRepository() {
      @Override
      public Optional<TravelPreference> findById(UserId userId) {
        return Optional.empty();
      }

      @Override
      public void save(UserId userId, TravelPreference preference) {}

      @Override
      public void saveInterests(UserId userId, List<Interest> interests) {}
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
