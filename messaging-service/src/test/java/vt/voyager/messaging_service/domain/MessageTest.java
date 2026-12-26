package vt.voyager.messaging_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.messaging_service.domain.aggregate.Message;
import vt.voyager.messaging_service.domain.exception.NotMessageSenderException;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageKind;
import vt.voyager.messaging_service.domain.value.SystemLine;
import vt.voyager.messaging_service.domain.value.UserId;

class MessageTest {
  private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

  private final UserId sender = new UserId(UUID.randomUUID());
  private final ConversationId conversation = new ConversationId(UUID.randomUUID());

  private Message message(MessageKind kind) {
    var id = new MessageId(conversation, 1);
    return kind == MessageKind.SYSTEM
        ? Message.line(id, sender, SystemLine.renamed("tên"), Instant.EPOCH)
        : Message.text(id, sender, UUID.randomUUID(), "chữ", null, Instant.EPOCH);
  }

  @Test
  void onlyTheSenderMayRecall() {
    assertThatCode(() -> message(MessageKind.TEXT).recallBy(sender, NOW))
        .doesNotThrowAnyException();
    var other = new UserId(UUID.randomUUID());
    assertThatThrownBy(() -> message(MessageKind.TEXT).recallBy(other, NOW))
        .isInstanceOf(NotMessageSenderException.class);
  }

  @Test
  void aSystemLineCanBeNeitherRecalledNorQuoted() {
    assertThatThrownBy(() -> message(MessageKind.SYSTEM).recallBy(sender, NOW))
        .isInstanceOf(NotMessageSenderException.class);
    assertThat(message(MessageKind.SYSTEM).quotable()).isFalse();
    assertThat(message(MessageKind.TEXT).quotable()).isTrue();
  }

  @Test
  void twoMessagesWithTheSameWordsAreTwoMessages() {
    var id = new MessageId(conversation, 1);
    var client = UUID.randomUUID();
    var first = Message.text(id, sender, client, "ok", null, NOW);
    var second = Message.text(new MessageId(conversation, 2), sender, client, "ok", null, NOW);

    assertThat(first).isNotEqualTo(second);
    assertThat(first)
        .isEqualTo(Message.text(id, sender, client, "khác", null, NOW))
        .hasSameHashCodeAs(Message.text(id, sender, client, "khác", null, NOW));
  }

  @Test
  void recallingEmptiesTheWordsAndTheQuoteOnce() {
    var message =
        Message.text(new MessageId(conversation, 3), sender, UUID.randomUUID(), "ok", 2L, NOW);
    assertThat(message.recalled()).isFalse();

    assertThat(message.recallBy(sender, NOW.plusSeconds(1))).isTrue();
    assertThat(message.recallBy(sender, NOW.plusSeconds(9))).isFalse();

    assertThat(message.recalled()).isTrue();
    assertThat(message.text()).isEmpty();
    assertThat(message.replyTo()).isNull();
    assertThat(message.recalledAt()).isEqualTo(NOW.plusSeconds(1));
    assertThat(message.id()).isEqualTo(new MessageId(conversation, 3));
    assertThat(message.quotable()).isTrue();
  }

  @Test
  void aSystemLineHasNoWordsAndItsOwnClientId() {
    var line = message(MessageKind.SYSTEM);

    assertThat(line.kind()).isEqualTo(MessageKind.SYSTEM);
    assertThat(line.text()).isEmpty();
    assertThat(line.clientMessageId()).isNotNull();
    assertThat(line.line()).isEqualTo(SystemLine.renamed("tên"));
  }

  @Test
  void aMessageMayCarryAPostAndForgetsItWhenRecalled() {
    var post = UUID.randomUUID();
    var message =
        Message.text(
            new MessageId(conversation, 4), sender, UUID.randomUUID(), "", null, post, NOW);
    assertThat(message.sharedPostId()).isEqualTo(post);
    assertThat(message(MessageKind.TEXT).sharedPostId()).isNull();

    message.recallBy(sender, NOW);

    assertThat(message.sharedPostId()).isNull();
  }
}
