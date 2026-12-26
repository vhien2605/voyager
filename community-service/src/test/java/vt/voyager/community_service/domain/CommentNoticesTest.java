package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.CommentNotices;
import vt.voyager.community_service.domain.value.NoticeReason;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** TC-024: bảng quyết định ai được báo. */
class CommentNoticesTest {
  private final UserId owner = user();
  private final UserId a = user();
  private final UserId b = user();
  private final UserId c = user();
  private final UserId m = user();

  private static UserId user() {
    return new UserId(UUID.randomUUID());
  }

  private Post post(PostVisibility visibility) {
    return Post.reconstitute(
        new PostId(UUID.randomUUID()), owner, UUID.randomUUID(), "x", visibility, null, true, false,
        1, Instant.EPOCH, null, ReactionCounts.NONE, 0, 0, 0, true, 1);
  }

  private static Circle circle(Set<UserId> friends, Set<UserId> blocked) {
    return new Circle(friends, Set.of(), blocked);
  }

  /** Người viết {@code actor}; ai cũng không chặn ai và không bị khoá, trừ phần ghi đè. */
  private final class Case {
    PostVisibility visibility = PostVisibility.PUBLIC;
    Circle actorCircle = Circle.EMPTY;
    Circle ownerCircle = Circle.EMPTY;
    final Map<UserId, Circle> circles = new HashMap<>();
    final Set<UserId> present = new HashSet<>(List.of(owner, a, b, c, m));

    Map<UserId, NoticeReason> of(UserId actor, UserId root, UserId answered, UserId... mentioned) {
      var all = new HashMap<UserId, Circle>();
      for (var who : List.of(owner, a, b, c, m)) {
        all.put(who, circles.getOrDefault(who, who.equals(owner) ? ownerCircle : Circle.EMPTY));
      }
      return CommentNotices.of(
          post(visibility), new Viewer(actor, actorCircle, false), ownerCircle, root, answered,
          Set.of(mentioned), all, present);
    }
  }

  @Test
  void eachPersonGetsOneReasonMentionFirstThenReplyThenComment() {
    var it = new Case();

    assertThat(it.of(a, null, null)).isEqualTo(Map.of(owner, NoticeReason.COMMENT));
    assertThat(it.of(c, a, b, b))
        .isEqualTo(
            Map.of(b, NoticeReason.MENTION, a, NoticeReason.REPLY, owner, NoticeReason.COMMENT));
    assertThat(it.of(c, a, a)).isEqualTo(Map.of(a, NoticeReason.REPLY, owner, NoticeReason.COMMENT));
    assertThat(it.of(b, owner, owner)).isEqualTo(Map.of(owner, NoticeReason.REPLY));
    assertThat(it.of(c, a, b, owner))
        .containsEntry(owner, NoticeReason.MENTION);
    assertThat(it.of(a, a, a)).isEqualTo(Map.of(owner, NoticeReason.COMMENT));
    assertThat(it.of(owner, null, null, owner)).isEmpty();
  }

  @Test
  void neverSomebodyBlockedWithTheWriter() {
    var it = new Case();
    it.actorCircle = circle(Set.of(), Set.of(b));

    assertThat(it.of(c, a, b, m)).containsOnlyKeys(owner, a, m);
  }

  @Test
  void neverALockedPerson() {
    var it = new Case();
    it.present.remove(b);

    assertThat(it.of(c, a, b)).containsOnlyKeys(owner, a);
  }

  @Test
  void neverSomebodyWhoMayNotSeeThePost() {
    var it = new Case();
    it.visibility = PostVisibility.FRIENDS;
    it.circles.put(a, circle(Set.of(owner), Set.of()));

    assertThat(it.of(c, a, b, m)).containsOnlyKeys(owner, a);
  }

  @Test
  void neverSomebodyFromWhomTheBranchIsHidden() {
    var it = new Case();
    it.circles.put(b, circle(Set.of(), Set.of(a)));

    assertThat(it.of(c, a, b)).containsOnlyKeys(owner, a);
  }
}
