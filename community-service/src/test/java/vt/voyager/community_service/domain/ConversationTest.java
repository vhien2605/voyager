package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.aggregate.Member;
import vt.voyager.community_service.domain.exception.AlreadyMemberException;
import vt.voyager.community_service.domain.exception.GroupFullException;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.exception.NotGroupAdminException;
import vt.voyager.community_service.domain.exception.VersionConflictException;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.GroupName;
import vt.voyager.community_service.domain.value.MemberRole;
import vt.voyager.community_service.domain.value.MessageId;
import vt.voyager.community_service.domain.value.SystemLine;
import vt.voyager.community_service.domain.value.UserId;

class ConversationTest {
  private final UserId an = new UserId(UUID.randomUUID());
  private final UserId binh = new UserId(UUID.randomUUID());
  private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

  private final Conversation conversation =
      Conversation.reconstitute(
          new ConversationId(UUID.randomUUID()),
          ConversationKind.DIRECT,
          null,
          0,
          7,
          Instant.EPOCH,
          List.of(person(an, MemberRole.MEMBER, 7), person(binh, MemberRole.MEMBER, 0)));

  private static Member person(UserId user, MemberRole role, long read) {
    return Member.reconstitute(user, role, read, read, false, 0, 0, Instant.EPOCH);
  }

  @Test
  void givesTheNextNumberAndKnowsItsPeople() {
    assertThat(conversation.nextSeq()).isEqualTo(8);
    assertThat(conversation.member(binh).userId()).isEqualTo(binh);
    assertThat(conversation.peerOf(an)).isEqualTo(binh);
    assertThat(conversation.peerOf(binh)).isEqualTo(an);
    assertThatThrownBy(() -> conversation.member(new UserId(UUID.randomUUID())))
        .isInstanceOf(NotFoundException.class);
  }

  @Test
  void aDirectConversationNeedsTwoDifferentPeople() {
    assertThatThrownBy(() -> Conversation.requireTwoPeople(an, new UserId(an.value())))
        .isInstanceOf(InvalidFieldException.class)
        .hasMessageContaining("userId");
  }

  private static UserId someone() {
    return new UserId(UUID.randomUUID());
  }

  /** Nhóm đã lưu: người đầu là quản trị, phiên bản 4, tin mới nhất số 9. */
  private static Conversation saved(List<UserId> people) {
    var members = new ArrayList<Member>();
    for (var user : people) {
      members.add(
          person(user, members.isEmpty() ? MemberRole.ADMIN : MemberRole.MEMBER, 3));
    }
    return Conversation.reconstitute(
        new ConversationId(UUID.randomUUID()),
        ConversationKind.GROUP,
        "Đà Nẵng",
        4,
        9,
        Instant.EPOCH,
        members);
  }

  private static List<UserId> people(int count) {
    return Stream.generate(ConversationTest::someone).limit(count).toList();
  }

  @Test
  void aNewGroupStartsWithItsCreatorAsAdminAndItsFirstLine() {
    var creator = someone();
    var founders = people(2);
    var id = new ConversationId(UUID.randomUUID());
    var group = Conversation.group(id, new GroupName("Đà Nẵng"), creator, founders, NOW);

    var line = group.writeLine(creator, SystemLine.created(founders, "Đà Nẵng"), NOW);

    assertThat(line.id()).isEqualTo(new MessageId(id, 1));
    assertThat(group.lastSeq()).isEqualTo(1);
    assertThat(group.lastMessageAt()).isEqualTo(NOW);
    assertThat(group.memberIds())
        .containsExactly(creator.value(), founders.get(0).value(), founders.get(1).value());
    assertThat(group.joined()).hasSize(3);
    assertThat(group.changed()).isEmpty();
    assertThat(group.joined()).extracting(Member::joinedSeq).containsOnly(1L);
    assertThat(group.joined()).extracting(Member::joinedPosition).containsExactly(1, 2, 3);
    assertThat(group.member(creator).role()).isEqualTo(MemberRole.ADMIN);
    assertThat(group.member(creator).readSeq()).isEqualTo(1);
    assertThat(group.member(founders.get(0)).role()).isEqualTo(MemberRole.MEMBER);
    assertThat(group.member(founders.get(0)).readSeq()).isZero();
  }

  @Test
  void writingTakesTheNextNumberAndMovesOnlyTheWriter() {
    var people = people(3);
    var group = saved(people);

    var first = group.write(people.get(1), UUID.randomUUID(), "một", null, NOW);
    var second = group.write(people.get(1), UUID.randomUUID(), "hai", 10L, NOW);

    assertThat(List.of(first.id().seq(), second.id().seq())).containsExactly(10L, 11L);
    assertThat(second.replyTo()).isEqualTo(10);
    assertThat(group.lastSeq()).isEqualTo(11);
    assertThat(group.changed()).extracting(Member::userId).containsExactly(people.get(1));
    assertThat(group.member(people.get(1)).readSeq()).isEqualTo(11);
    assertThat(group.member(people.get(1)).deliveredSeq()).isEqualTo(11);
    assertThat(group.member(people.get(0)).readSeq()).isEqualTo(3);
    assertThat(group.joined()).isEmpty();
    assertThat(group.left()).isEmpty();
  }

  @Test
  void onlyTheAdminRenamesAndOnlyFromTheVersionItRead() {
    var people = people(3);
    var group = saved(people);

    assertThatThrownBy(() -> group.rename(people.get(1), new GroupName("mới"), 3))
        .isInstanceOf(NotGroupAdminException.class);
    assertThatThrownBy(() -> group.rename(people.get(0), new GroupName("mới"), 3))
        .isInstanceOf(VersionConflictException.class);
    assertThat(group.rename(people.get(0), new GroupName("Đà Nẵng"), 4)).isFalse();
    assertThat(group.version()).isEqualTo(4);
    assertThat(group.rename(people.get(0), new GroupName("mới"), 4)).isTrue();
    assertThat(group.name()).isEqualTo("mới");
    assertThat(group.version()).isEqualTo(5);
    assertThatThrownBy(
            () -> conversation.rename(an, new GroupName("mới"), 0))
        .isInstanceOf(InvalidFieldException.class);
  }

  @Test
  void theFiftiethPersonFitsTheFiftyFirstDoesNot() {
    var people = people(49);
    var group = saved(people);
    var two = people(2);

    assertThatThrownBy(() -> group.add(people.get(3), two, NOW))
        .isInstanceOf(GroupFullException.class);
    assertThatThrownBy(() -> group.add(people.get(3), List.of(people.get(0)), NOW))
        .isInstanceOf(AlreadyMemberException.class);
    assertThat(group.joined()).isEmpty();

    group.add(people.get(3), List.of(two.get(0)), NOW);

    assertThat(group.memberIds()).hasSize(50).endsWith(two.get(0).value());
    assertThat(group.joined()).extracting(Member::userId).containsExactly(two.get(0));
    assertThat(group.member(two.get(0)).joinedSeq()).isEqualTo(10);
    assertThat(group.member(two.get(0)).joinedPosition()).isEqualTo(1);
    assertThat(group.writeLine(people.get(3), SystemLine.added(two), NOW).id().seq())
        .isEqualTo(10);
    assertThat(group.changed()).extracting(Member::userId).containsExactly(people.get(3));
  }

  @Test
  void theEarliestOneLeftSucceedsTheAdmin() {
    var people = people(3);
    var group = saved(people);

    assertThatThrownBy(() -> group.remove(people.get(1), people.get(2)))
        .isInstanceOf(NotGroupAdminException.class);
    assertThatThrownBy(() -> group.remove(people.get(0), someone()))
        .isInstanceOf(NotFoundException.class);
    assertThat(group.remove(people.get(0), people.get(0))).contains(people.get(1));

    assertThat(group.left()).containsExactly(people.get(0));
    assertThat(group.memberIds())
        .containsExactly(people.get(1).value(), people.get(2).value());
    assertThat(group.member(people.get(1)).role()).isEqualTo(MemberRole.ADMIN);
    assertThat(group.changed()).extracting(Member::userId).containsExactly(people.get(1));

    group.writeLine(people.get(0), SystemLine.left(people.get(1)), NOW);
    assertThat(group.changed()).extracting(Member::userId).containsExactly(people.get(1));
    assertThat(group.remove(people.get(1), people.get(2))).isEmpty();
    assertThat(group.remove(people.get(1), people.get(1))).isEmpty();
    assertThat(group.memberIds()).isEmpty();
  }

  @Test
  void aConversationAndAMemberAreWhoTheyAreNotWhatTheyHold() {
    var id = new ConversationId(UUID.randomUUID());
    var one = Conversation.direct(id, an, binh, NOW);
    var same = Conversation.direct(id, binh, an, NOW.plusSeconds(1));

    assertThat(one).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(one).isNotEqualTo(conversation);
    assertThat(person(an, MemberRole.ADMIN, 1))
        .isEqualTo(person(an, MemberRole.MEMBER, 9))
        .hasSameHashCodeAs(person(an, MemberRole.MEMBER, 9))
        .isNotEqualTo(person(binh, MemberRole.ADMIN, 1));
  }
}
