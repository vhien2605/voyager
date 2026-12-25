package vt.voyager.user_service.application.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.Relationship;
import vt.voyager.user_service.domain.value.UserId;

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
            "an", "An", null, null, null, null, visibility, relationship, false, false);

    assertThat(profile.detailsVisible()).isEqualTo(visible);
  }

  @Test
  void someoneWhoBlocksTheViewerKeepsOnlyTheId() {
    var id = new UserId(UUID.randomUUID());

    var profile =
        new PublicProfile(
            id, "an", "An", "512", "128", "bio", "Huế", ProfileVisibility.MEMBERS,
            Relationship.NONE, false, true);

    assertThat(profile.userId()).isEqualTo(id);
    assertThat(
            java.util.stream.Stream.of(
                profile.username(),
                profile.displayName(),
                profile.avatarUrl512(),
                profile.avatarUrl128(),
                profile.bio(),
                profile.location()))
        .containsOnlyNulls();
    assertThat(profile.detailsVisible()).isFalse();
  }
}
