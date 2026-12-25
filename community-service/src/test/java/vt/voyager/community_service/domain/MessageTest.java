package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.exception.NotMessageSenderException;
import vt.voyager.community_service.domain.value.Message;
import vt.voyager.community_service.domain.value.MessageKind;
import vt.voyager.community_service.domain.value.UserId;

class MessageTest {
  private final UserId sender = new UserId(UUID.randomUUID());

  private Message message(MessageKind kind) {
    return new Message(
        1, sender, UUID.randomUUID(), kind, "chữ", Instant.EPOCH, false, null, List.of());
  }

  @Test
  void onlyTheSenderMayRecall() {
    assertThatCode(() -> message(MessageKind.TEXT).requireRecallableBy(sender))
        .doesNotThrowAnyException();
    var other = new UserId(UUID.randomUUID());
    assertThatThrownBy(() -> message(MessageKind.TEXT).requireRecallableBy(other))
        .isInstanceOf(NotMessageSenderException.class);
  }

  @Test
  void aSystemLineCanBeNeitherRecalledNorQuoted() {
    assertThatThrownBy(() -> message(MessageKind.SYSTEM).requireRecallableBy(sender))
        .isInstanceOf(NotMessageSenderException.class);
    assertThat(message(MessageKind.SYSTEM).quotable()).isFalse();
    assertThat(message(MessageKind.TEXT).quotable()).isTrue();
  }
}
