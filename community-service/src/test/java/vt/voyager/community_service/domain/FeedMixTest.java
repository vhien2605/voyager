package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.FeedMix;

/** TC-015: luật xen kẽ N1. */
class FeedMixTest {

  @Test
  void theLinesTakeTurnsStartingWithAnAcquaintance() {
    var mix = FeedMix.of(List.of("q1", "q2", "q3"), List.of("d1", "d2", "d3"), true, 5);

    assertThat(mix.items()).containsExactly("q1", "d1", "q2", "d2", "q3");
    assertThat(mix.fromAcquaintances()).isEqualTo(3);
    assertThat(mix.fromRecommended()).isEqualTo(2);
    assertThat(mix.acquaintanceTurn()).isFalse();
  }

  @Test
  void theNextPageGoesOnWithWhoseTurnItIs() {
    var mix = FeedMix.of(List.of("q4"), List.of("d3", "d4"), false, 3);

    assertThat(mix.items()).containsExactly("d3", "q4", "d4");
    assertThat(mix.acquaintanceTurn()).isTrue();
  }

  @Test
  void anEmptyLineLetsTheOtherOneFill() {
    assertThat(FeedMix.of(List.of(), List.of("d1", "d2", "d3"), true, 2).items())
        .containsExactly("d1", "d2");
    var mix = FeedMix.of(List.of("q1", "q2", "q3", "q4"), List.of("d1"), true, 10);

    assertThat(mix.items()).containsExactly("q1", "d1", "q2", "q3", "q4");
    assertThat(mix.fromAcquaintances()).isEqualTo(4);
    assertThat(mix.fromRecommended()).isEqualTo(1);
    // Lấy cuối là người quen nên tới lượt đề xuất.
    assertThat(mix.acquaintanceTurn()).isFalse();
  }

  @Test
  void nothingToTakeLeavesTheTurnAsItWas() {
    var mix = FeedMix.of(List.<String>of(), List.of(), false, 10);

    assertThat(mix.items()).isEmpty();
    assertThat(mix.acquaintanceTurn()).isFalse();
  }
}
