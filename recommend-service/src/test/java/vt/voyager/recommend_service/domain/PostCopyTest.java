package vt.voyager.recommend_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.recommend_service.domain.aggregate.PostCopy;
import vt.voyager.recommend_service.domain.value.PostText;
import vt.voyager.recommend_service.domain.value.PostTopic;

class PostCopyTest {

  @Test
  void theCopyHasTheWordsOfBothTextsAndTheTopicsAndHashtagsOfTheLiveOne() {
    var copy =
        PostCopy.of(
            UUID.randomUUID(),
            3,
            UUID.randomUUID(),
            Instant.now(),
            "PUBLIC",
            true,
            false,
            false,
            0,
            new PostText("Tắm biển #he", List.of("he")),
            new PostText("Leo núi #dong", List.of("dong")));

    assertThat(copy.words()).containsExactlyInAnyOrder("tam", "bien", "he", "leo", "nui", "dong");
    assertThat(copy.hashtags()).containsExactly("he");
    assertThat(copy.topics()).containsExactly(PostTopic.BEACH);
    assertThat(copy.version()).isEqualTo(3);
    assertThat(copy.isRemoved()).isFalse();
  }

  @Test
  void aRemovedCopyKeepsOnlyItsIdAndVersion() {
    var id = UUID.randomUUID();

    var copy = PostCopy.removed(id, 4);

    assertThat(copy.id()).isEqualTo(id);
    assertThat(copy.version()).isEqualTo(4);
    assertThat(copy.isRemoved()).isTrue();
    assertThat(copy.words()).isEmpty();
  }
}
