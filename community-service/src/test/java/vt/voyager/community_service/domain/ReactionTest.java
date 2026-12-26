package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.Reaction;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ReactionId;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.UserId;

class ReactionTest {
  private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

  private final ReactionId id = new ReactionId(UUID.randomUUID(), new UserId(UUID.randomUUID()));
  private final PostId post = new PostId(UUID.randomUUID());

  @Test
  void changingTheKindKeepsTheTimeOfTheFirstReaction() {
    var reaction = Reaction.first(id, post, ReactionKind.LIKE, NOW);

    reaction.change(ReactionKind.LOVE);

    assertThat(reaction.id()).isEqualTo(id);
    assertThat(reaction.postId()).isEqualTo(post);
    assertThat(reaction.kind()).isEqualTo(ReactionKind.LOVE);
    assertThat(reaction.at()).isEqualTo(NOW);
  }

  @Test
  void theSamePersonOnTheSamePlaceIsTheSameReactionWhateverTheKind() {
    var liked = Reaction.first(id, post, ReactionKind.LIKE, NOW);
    var angry = Reaction.reconstitute(id, post, ReactionKind.ANGRY, NOW.plusSeconds(1));
    var other =
        Reaction.first(
            new ReactionId(id.target(), new UserId(UUID.randomUUID())),
            post,
            ReactionKind.LIKE,
            NOW);

    assertThat(liked).isEqualTo(angry).hasSameHashCodeAs(angry).isNotEqualTo(other);
  }
}
