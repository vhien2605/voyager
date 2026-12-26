package vt.voyager.recommend_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.recommend_service.domain.value.PostTopic;
import vt.voyager.recommend_service.domain.value.Recommendation;
import vt.voyager.recommend_service.domain.value.Recommendation.Candidate;
import vt.voyager.recommend_service.domain.value.Signals;

/** TC-014: luật N5, N6, N8. */
class RecommendationTest {

  private static Candidate post() {
    return new Candidate(UUID.randomUUID(), UUID.randomUUID());
  }

  private static List<UUID> ids(Candidate... posts) {
    return List.of(posts).stream().map(Candidate::postId).toList();
  }

  @Test
  void fittingAndPopularAlternateAndTheLongerSideFillsTheRest() {
    var a = post();
    var b = post();
    var c = post();
    var d = post();

    assertThat(Recommendation.mix(List.of(a), List.of(b, c, d), 10).postIds())
        .isEqualTo(ids(a, b, c, d));
    // Bài đã lấy ở bên hợp thì bên kia bỏ qua.
    assertThat(Recommendation.mix(List.of(a, b), List.of(a, c, d), 3).postIds())
        .isEqualTo(ids(a, c, b));
    assertThat(Recommendation.mix(List.of(), List.of(c, d), 10).postIds()).isEqualTo(ids(c, d));
  }

  @Test
  void anAuthorHasAtMostTwoPostsInAnyTenInARow() {
    var busy = UUID.randomUUID();
    var posts = new ArrayList<Candidate>();
    for (int i = 0; i < 30; i++) {
      posts.add(new Candidate(UUID.randomUUID(), busy));
    }
    for (int i = 0; i < 40; i++) {
      posts.add(post());
    }

    var mixed = Recommendation.mix(List.of(), posts, 40).postIds();

    var byBusy = posts.subList(0, 30).stream().map(Candidate::postId).toList();
    assertThat(mixed).hasSize(40);
    for (int from = 0; from + 10 <= mixed.size(); from++) {
      assertThat(mixed.subList(from, from + 10).stream().filter(byBusy::contains).count())
          .isLessThanOrEqualTo(2);
    }
    assertThat(mixed.subList(0, 2)).isEqualTo(byBusy.subList(0, 2));
  }

  @Test
  void withNobodyElseLeftTheAuthorGoesOverTheLimit() {
    var busy = UUID.randomUUID();
    var posts = new ArrayList<Candidate>();
    for (int i = 0; i < 5; i++) {
      posts.add(new Candidate(UUID.randomUUID(), busy));
    }
    posts.add(post());

    var mixed = Recommendation.mix(List.of(), posts, 500).postIds();

    assertThat(mixed)
        .containsExactly(
            posts.get(0).postId(),
            posts.get(1).postId(),
            posts.get(5).postId(),
            posts.get(2).postId(),
            posts.get(3).postId(),
            posts.get(4).postId());
  }

  @Test
  void stylesBecomeTopics() {
    var signals =
        Signals.of(
            List.of("FOOD"), List.of("NATURE", "RELAXATION", "CULTURE"), List.of(), List.of(), List.of());

    assertThat(signals.interests()).containsExactly(PostTopic.FOOD);
    assertThat(signals.styles())
        .containsExactlyInAnyOrder(
            PostTopic.BEACH, PostTopic.MOUNTAIN, PostTopic.CAFE, PostTopic.HISTORY);
    assertThat(Signals.of(List.of(), List.of("ADVENTURE"), List.of(), List.of(), List.of()).styles())
        .containsExactly(PostTopic.MOUNTAIN);
    assertThat(Signals.of(List.of(), List.of(), List.of(), List.of(), List.of()).isEmpty()).isTrue();
    assertThat(signals.isEmpty()).isFalse();
  }
}
