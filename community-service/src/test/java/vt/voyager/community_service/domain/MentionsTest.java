package vt.voyager.community_service.domain;

import vt.voyager.community_service.domain.value.PostId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.Mentions;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** TC-028 phần luật: số trong chữ, giới hạn, ai được báo. */
class MentionsTest {
  private final UserId an = id();
  private final UserId binh = id();

  private static UserId id() {
    return new UserId(UUID.randomUUID());
  }

  private static void assertRefused(Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            InvalidFieldException.class, e -> assertThat(e.getField()).isEqualTo("mentions"));
  }

  @Test
  void onlyNewNumbersThatAreInTheTextAreToBeChecked() {
    var saved = List.of(new Mention(1, an));
    var requested = List.of(new Mention(1, binh), new Mention(2, binh), new Mention(3, id()));

    assertThat(Mentions.fresh("@[1] và @[2]", saved, requested))
        .containsExactly(new Mention(2, binh));
    assertThat(Mentions.fresh("@[2]", List.of(), null)).isEmpty();
    assertThat(Mentions.fresh(null, List.of(), requested)).isEmpty();
  }

  @Test
  void brokenEntriesAndTwoNumbersForOnePersonAreRefused() {
    assertRefused(() -> Mentions.fresh("@[0]", List.of(), List.of(new Mention(0, an))));
    assertRefused(() -> Mentions.fresh("x", List.of(), List.of(new Mention(1_000_000_000, an))));
    assertRefused(
        () ->
            Mentions.fresh(
                "@[1] @[2]", List.of(), List.of(new Mention(1, an), new Mention(2, an))));
    assertRefused(
        () ->
            Mentions.fresh(
                "@[1]", List.of(), List.of(new Mention(1, an), new Mention(1, binh))));
    assertRefused(
        () ->
            Mentions.fresh(
                "@[1] @[2]", List.of(new Mention(1, an)), List.of(new Mention(2, an))));
    // Số cũ đã mất khỏi chữ thì người đó nhắc lại bằng số khác được.
    assertThat(Mentions.fresh("@[2]", List.of(new Mention(1, an)), List.of(new Mention(2, an))))
        .hasSize(1);
    // Gửi lặp đúng một cặp thì tính là một.
    assertThat(
            Mentions.fresh("@[1]", List.of(), List.of(new Mention(1, an), new Mention(1, an))))
        .hasSize(1);
  }

  @Test
  void twentyPeopleAreTheMostSavedOnesIncluded() {
    var people =
        IntStream.rangeClosed(1, 21).mapToObj(i -> new Mention(i, id())).toList();
    var text =
        people.stream().map(it -> "@[" + it.number() + "]").collect(Collectors.joining(" "));

    assertThat(Mentions.fresh(text, List.of(), people.subList(0, 20))).hasSize(20);
    assertRefused(() -> Mentions.fresh(text, List.of(), people));
    assertRefused(
        () -> Mentions.fresh(text, people.subList(0, 20), people.subList(20, 21)));
  }

  @Test
  void aRefusedPlaceBecomesPlainTextAndAMentionCountsAsOneCharacter() {
    var stranger = id();
    var fresh = List.of(new Mention(2, binh), new Mention(3, stranger));

    var marked =
        Mentions.apply(
            "@[1] @[2] @[3] @[3] @[9]",
            List.of(new Mention(1, an), new Mention(5, id())),
            fresh,
            Map.of(stranger, "Lạ $1 \\"));

    assertThat(marked.text()).isEqualTo("@[1] @[2] Lạ $1 \\ Lạ $1 \\ @[9]");
    assertThat(marked.counted()).isEqualTo("@ @ Lạ $1 \\ Lạ $1 \\ @[9]");
    assertThat(marked.mentions()).containsExactly(new Mention(1, an), new Mention(2, binh));
    assertThat(marked.added()).containsExactly(binh);
    assertThat(marked.body("")).isEmpty();
  }

  @Test
  void aPersonSavedUnderAnotherNumberIsNotNewAgain() {
    var marked =
        Mentions.apply("@[2]", List.of(new Mention(1, an)), List.of(new Mention(2, an)), Map.of());

    assertThat(marked.mentions()).containsExactly(new Mention(2, an));
    assertThat(marked.added()).isEmpty();
  }

  @Test
  void onlyThoseWhoMaySeeThePostAreNotified() {
    var friend = id();
    var stranger = id();
    var me = new Viewer(an, new Circle(Set.of(friend), Set.of(), Set.of()), false);
    var added = Set.of(an, friend, stranger);
    var expected =
        Map.of(
            PostVisibility.PUBLIC, Set.of(friend, stranger),
            PostVisibility.FRIENDS, Set.of(friend),
            PostVisibility.ONLY_ME, Set.<UserId>of());

    expected.forEach(
        (visibility, people) ->
            assertThat(Mentions.toNotify(post(visibility, false), me, added))
                .as(visibility.name())
                .isEqualTo(people));
    assertThat(Mentions.toNotify(post(PostVisibility.PUBLIC, true), me, added)).isEmpty();
  }

  private Post post(PostVisibility visibility, boolean broken) {
    return Post.reconstitute(
        new PostId(UUID.randomUUID()), an, UUID.randomUUID(), "", visibility, null, true, broken,
        1, Instant.EPOCH, null, ReactionCounts.NONE, 0, 0, 0, true, 1);
  }
}
