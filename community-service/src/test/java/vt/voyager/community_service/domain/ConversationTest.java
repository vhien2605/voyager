package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.Member;
import vt.voyager.community_service.domain.value.MemberRole;
import vt.voyager.community_service.domain.value.UserId;

class ConversationTest {
  private final UserId an = new UserId(UUID.randomUUID());
  private final UserId binh = new UserId(UUID.randomUUID());
  private final Conversation conversation =
      new Conversation(
          UUID.randomUUID(),
          ConversationKind.DIRECT,
          null,
          0,
          7,
          List.of(
              new Member(an, MemberRole.MEMBER, 7, 7, false),
              new Member(binh, MemberRole.MEMBER, 0, 0, false)));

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
}
