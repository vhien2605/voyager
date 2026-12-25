package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.ContentRemoval;
import vt.voyager.community_service.domain.value.ContentKind;
import vt.voyager.community_service.domain.value.UserId;

class ContentRemovalTest {
  private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

  private final UserId moderator = new UserId(UUID.randomUUID());
  private final UUID content = UUID.randomUUID();

  private ContentRemoval of(UserId author) {
    return ContentRemoval.of(moderator, author, ContentKind.POST, content, NOW, NOW);
  }

  @Test
  void theAuthorIsToldOnlyWhenSomebodyElseRemoves() {
    assertThat(of(new UserId(UUID.randomUUID())).tellsAuthor()).isTrue();
    assertThat(of(moderator).tellsAuthor()).isFalse();
  }

  @Test
  void twoRemovalsOfTheSameContentAreTwo() {
    var one = of(moderator);

    assertThat(one).isEqualTo(one).isNotEqualTo(of(moderator));
    assertThat(one.contentId()).isEqualTo(content);
  }
}
