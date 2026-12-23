package vt.voyager.user_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Bảng "Mức xem đầy đủ" trong SRS của M16. */
class PublicProfileTest {

  @ParameterizedTest
  @CsvSource({
    "MEMBERS, SELF, true", "MEMBERS, FRIENDS, true", "MEMBERS, NONE, true",
    "MEMBERS, OUTGOING, true", "MEMBERS, INCOMING, true",
    "FRIENDS, SELF, true", "FRIENDS, FRIENDS, true", "FRIENDS, NONE, false",
    "FRIENDS, OUTGOING, false", "FRIENDS, INCOMING, false",
    "ONLY_ME, SELF, true", "ONLY_ME, FRIENDS, false", "ONLY_ME, NONE, false",
    "ONLY_ME, OUTGOING, false", "ONLY_ME, INCOMING, false"
  })
  void detailsFollowTheLevelAndTheRelationship(
      ProfileVisibility visibility, Relationship relationship, boolean visible) {
    var profile =
        new PublicProfile(
            new UserId(UUID.randomUUID()),
            "an", "An", null, null, null, null, visibility, relationship, false);

    assertThat(profile.detailsVisible()).isEqualTo(visible);
  }
}
