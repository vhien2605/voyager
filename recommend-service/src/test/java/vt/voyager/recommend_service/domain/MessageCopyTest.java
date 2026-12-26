package vt.voyager.recommend_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.recommend_service.domain.aggregate.MessageCopy;
import vt.voyager.recommend_service.domain.value.FoldedText;
import vt.voyager.recommend_service.domain.value.MessageRef;

class MessageCopyTest {
  private final MessageRef ref = new MessageRef(UUID.randomUUID(), 3);
  private final Instant sentAt = Instant.parse("2026-12-26T10:00:00.123Z");

  @Test
  void aLiveMessageIsVersionOneAndKeepsOnlyFoldedText() {
    var copy = MessageCopy.of(ref, sentAt, "Đi Đà Lạt");

    assertThat(copy.id()).isEqualTo(ref);
    assertThat(copy.isRemoved()).isFalse();
    assertThat(copy.version()).isEqualTo(1);
    assertThat(copy.sentAt()).isEqualTo(sentAt);
    assertThat(copy.text()).isEqualTo(new FoldedText("di da lat"));
  }

  @Test
  void aMessageWithoutTextIsRemovedAndOutranksTheLiveOne() {
    var recalled = MessageCopy.of(ref, sentAt, null);
    var gone = MessageCopy.removed(ref);

    for (var copy : new MessageCopy[] {recalled, gone}) {
      assertThat(copy.isRemoved()).isTrue();
      assertThat(copy.version()).isEqualTo(2);
      assertThat(copy.text()).isNull();
      assertThat(copy.sentAt()).isNull();
    }
  }
}
