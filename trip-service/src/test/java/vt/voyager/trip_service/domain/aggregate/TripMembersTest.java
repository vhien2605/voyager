package vt.voyager.trip_service.domain.aggregate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.exception.NotFoundException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.value.Circle;
import vt.voyager.trip_service.domain.value.TripDetails;
import vt.voyager.trip_service.domain.value.TripMember;
import vt.voyager.trip_service.domain.value.TripRole;
import vt.voyager.trip_service.domain.value.TripStatus;

/** TC-007 phía domain: giới hạn 20, vai trò, rời, lời mời (FR-007, RULE-14, RULE-15). */
class TripMembersTest {
  private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
  private static final UUID OWNER = UUID.randomUUID();

  private static Trip trip(int extraViewers) {
    var members = new ArrayList<TripMember>();
    members.add(new TripMember(OWNER, TripRole.OWNER, NOW));
    for (int i = 0; i < extraViewers; i++) {
      members.add(new TripMember(UUID.randomUUID(), TripRole.VIEWER, NOW));
    }
    return Trip.restore(
        UUID.randomUUID(),
        TripDetails.of("Hội An", null, null, null, null, null, null, null),
        TripStatus.PLANNING,
        1,
        List.of(),
        members,
        OWNER,
        NOW,
        NOW);
  }

  private static String code(Throwable e) {
    return e instanceof RuleViolationException r ? r.code() : ((NotFoundException) e).code();
  }

  @Test
  void membersPlusPendingAreLimitedToTwenty() {
    var t = trip(17);
    t.checkCapacity(1, 1);
    assertThatThrownBy(() -> t.checkCapacity(1, 2))
        .satisfies(e -> assertThat(code(e)).isEqualTo("LIMIT_EXCEEDED"));
    assertThat(t.owner()).isEqualTo(OWNER);
  }

  @Test
  void addMemberChecksTheLimitAndDuplicates() {
    var full = trip(19);
    assertThatThrownBy(() -> full.addMember(UUID.randomUUID(), TripRole.EDITOR, NOW))
        .satisfies(e -> assertThat(code(e)).isEqualTo("LIMIT_EXCEEDED"));
    var t = trip(0);
    var minh = UUID.randomUUID();
    t.addMember(minh, TripRole.EDITOR, NOW);
    assertThat(t.roleOf(minh)).contains(TripRole.EDITOR);
    assertThatThrownBy(() -> t.addMember(minh, TripRole.VIEWER, NOW))
        .satisfies(e -> assertThat(code(e)).isEqualTo("ALREADY_MEMBER"));
  }

  @Test
  void ownerRoleIsFixedAndOnlyEditorOrViewerCanBeGiven() {
    var t = trip(0);
    var minh = UUID.randomUUID();
    t.addMember(minh, TripRole.EDITOR, NOW);

    t.changeRole(minh, TripRole.VIEWER);

    assertThat(t.roleOf(minh)).contains(TripRole.VIEWER);
    assertThat(t.members()).extracting(TripMember::userId).containsExactly(OWNER, minh);
    assertThatThrownBy(() -> t.changeRole(OWNER, TripRole.VIEWER))
        .satisfies(e -> assertThat(code(e)).isEqualTo("OWNER_ROLE_FIXED"));
    assertThatThrownBy(() -> t.changeRole(UUID.randomUUID(), TripRole.VIEWER))
        .satisfies(e -> assertThat(code(e)).isEqualTo("MEMBER_NOT_FOUND"));
    assertThatThrownBy(() -> t.changeRole(minh, TripRole.OWNER))
        .isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> t.addMember(UUID.randomUUID(), TripRole.OWNER, NOW))
        .isInstanceOf(InvalidInputException.class);
  }

  @Test
  void ownerCannotLeaveAndOthersAreRemoved() {
    var t = trip(0);
    var minh = UUID.randomUUID();
    t.addMember(minh, TripRole.VIEWER, NOW);

    t.removeMember(minh);

    assertThat(t.roleOf(minh)).isEmpty();
    assertThatThrownBy(() -> t.removeMember(OWNER))
        .satisfies(e -> assertThat(code(e)).isEqualTo("OWNER_CANNOT_LEAVE"));
    assertThatThrownBy(() -> t.removeMember(minh))
        .satisfies(e -> assertThat(code(e)).isEqualTo("MEMBER_NOT_FOUND"));
  }

  @Test
  void invitationMovesOnceFromPending() {
    var lan = UUID.randomUUID();
    var invitation =
        Invitation.create(UUID.randomUUID(), UUID.randomUUID(), lan, TripRole.EDITOR, OWNER, NOW);
    assertThat(invitation.pending()).isTrue();

    invitation.accept(NOW.plusSeconds(5));

    assertThat(invitation.status()).isEqualTo(Invitation.Status.ACCEPTED);
    assertThat(invitation.respondedAt()).isEqualTo(NOW.plusSeconds(5));
    assertThatThrownBy(() -> invitation.decline(NOW))
        .satisfies(e -> assertThat(code(e)).isEqualTo("INVITATION_NOT_PENDING"));
    assertThatThrownBy(() -> invitation.cancel(NOW))
        .satisfies(e -> assertThat(code(e)).isEqualTo("INVITATION_NOT_PENDING"));
    var other =
        Invitation.create(UUID.randomUUID(), UUID.randomUUID(), lan, TripRole.VIEWER, OWNER, NOW);
    other.cancel(NOW);
    assertThat(other.status()).isEqualTo(Invitation.Status.CANCELLED);
    var third =
        Invitation.create(UUID.randomUUID(), UUID.randomUUID(), lan, TripRole.VIEWER, OWNER, NOW);
    third.decline(NOW);
    assertThat(third.status()).isEqualTo(Invitation.Status.DECLINED);
    assertThatThrownBy(
            () ->
                Invitation.create(
                    UUID.randomUUID(), UUID.randomUUID(), lan, TripRole.OWNER, OWNER, NOW))
        .isInstanceOf(InvalidInputException.class);
  }

  @Test
  void onlyFriendsWithoutBlockAreInvitable() {
    var friend = UUID.randomUUID();
    var blocked = UUID.randomUUID();
    var circle =
        new Circle(java.util.Set.of(friend, blocked), java.util.Set.of(blocked));

    assertThat(circle.invitable(friend)).isTrue();
    assertThat(circle.invitable(blocked)).isFalse();
    assertThat(circle.invitable(UUID.randomUUID())).isFalse();
  }
}
