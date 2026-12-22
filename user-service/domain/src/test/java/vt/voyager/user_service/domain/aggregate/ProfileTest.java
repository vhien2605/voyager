package vt.voyager.user_service.domain.aggregate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.user_service.domain.value.DataGroup;
import vt.voyager.user_service.domain.value.UserId;

class ProfileTest {
  private final UserId id = new UserId(UUID.randomUUID());

  @Test
  void newProfileUsesVietnameseDongAndGrantsEveryDataGroup() {
    Profile profile = Profile.create(id, "an@example.test", "Nguyen An");

    assertThat(profile.language()).isEqualTo("vi");
    assertThat(profile.currency()).isEqualTo("VND");
    assertThat(profile.consents())
        .containsOnlyKeys(DataGroup.PROFILE, DataGroup.INTERESTS, DataGroup.BUDGET, DataGroup.ACTIVITY)
        .allSatisfy((group, enabled) -> assertThat(enabled).isTrue());
  }

  @Test
  void displayNameFallsBackToTheEmailNameWhenTheTokenHasNone() {
    assertThat(Profile.create(id, "an@example.test", "  ").displayName()).isEqualTo("an");
    assertThat(Profile.create(id, "an@example.test", null).displayName()).isEqualTo("an");
  }

  @Test
  void displayNameIsCutToOneHundredCharacters() {
    assertThat(Profile.create(id, "an@example.test", "a".repeat(101)).displayName()).hasSize(100);
  }

  @Test
  void userIdAndEmailAreRequired() {
    assertThatThrownBy(() -> new UserId(null)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> Profile.create(id, null, "An")).isInstanceOf(NullPointerException.class);
  }
}
