package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import vt.voyager.community_service.adapter.outbound.messaging.ReceiptSignalAdapter;
import vt.voyager.community_service.domain.value.UserId;

/** Một vòng gửi Receipt, chạy tay trên database thật với RabbitMQ giả. */
class ReceiptRoundIntegrationTest extends ApiTestSupport {

  @Autowired JdbcClient client;

  private final RabbitTemplate broker = mock(RabbitTemplate.class);

  private ReceiptSignalAdapter adapter() {
    return new ReceiptSignalAdapter(client, broker, json, Clock.systemUTC());
  }

  private List<String> sent() {
    var bodies = new ArrayList<String>();
    doAnswer(
            call -> {
              bodies.add(new String(call.<Message>getArgument(2).getBody()));
              return null;
            })
        .when(broker)
        .send(eq("voyager.community"), eq("chat.receipts.changed"), any(Message.class));
    return bodies;
  }

  private void move(Member member, String conversation, long seq) {
    jdbc.update(
        "update conversation_members set delivered_seq = ?, read_seq = ?"
            + " where conversation_id = ?::uuid and user_id = ?",
        seq,
        seq,
        conversation,
        member.id());
  }

  @Test
  void aChangeThatArrivesWhileARoundIsBeingSentGoesOutInTheNextRound() {
    var chat = chat();
    var adapter = adapter();
    var conversation = UUID.fromString(chat.id());
    var bodies = new ArrayList<String>();
    doAnswer(
            call -> {
              bodies.add(new String(call.<Message>getArgument(2).getBody()));
              if (bodies.size() == 1) {
                move(chat.b(), chat.id(), 2);
                adapter.changed(conversation, new UserId(chat.b().id()));
              }
              return null;
            })
        .when(broker)
        .send(anyString(), anyString(), any(Message.class));
    move(chat.b(), chat.id(), 1);
    adapter.changed(conversation, new UserId(chat.b().id()));

    adapter.publish();
    adapter.publish();
    adapter.publish();

    assertThat(bodies).hasSize(2);
    assertThat(bodies.get(0)).contains("\"readSeq\":1");
    assertThat(bodies.get(1)).contains("\"readSeq\":2");
  }

  @Test
  void oneSignalPerConversationCarriesOnlyChangedPeopleWhoAreStillMembers() {
    var first = chat();
    var second = chat();
    var gone = chat();
    var bodies = sent();
    var adapter = adapter();
    var outsider = member();
    adapter.changed(UUID.fromString(first.id()), new UserId(first.a().id()));
    adapter.changed(UUID.fromString(first.id()), new UserId(first.a().id()));
    adapter.changed(UUID.fromString(first.id()), new UserId(outsider.id()));
    adapter.changed(UUID.fromString(second.id()), new UserId(second.b().id()));
    adapter.changed(UUID.fromString(gone.id()), new UserId(outsider.id()));

    adapter.publish();

    assertThat(bodies).hasSize(2);
    var one = bodies.stream().filter(it -> it.contains(first.id())).findFirst().orElseThrow();
    var payload = json.readTree(one).path("payload");
    assertThat(payload.path("receipts")).hasSize(1);
    assertThat(payload.path("receipts").get(0).path("userId").asString())
        .isEqualTo(first.a().id().toString());
    assertThat(payload.path("recipientIds")).hasSize(2);
    assertThat(one).doesNotContain(outsider.id().toString());
  }

  @Test
  void aRoundOverHundredsOfConversationsSendsExactlyOneSignalEach() {
    var reader = member();
    var conversations =
        IntStream.range(0, 300).mapToObj(i -> group(List.of(reader))).toList();
    var bodies = sent();
    var adapter = adapter();
    conversations.forEach(it -> adapter.changed(UUID.fromString(it), new UserId(reader.id())));

    adapter.publish();

    assertThat(bodies)
        .extracting(it -> json.readTree(it).path("payload").path("conversationId").asString())
        .containsExactlyInAnyOrderElementsOf(conversations);
  }

  @Test
  void aFailedRoundIsDroppedAndTheNextOneStartsClean() {
    var chat = chat();
    var adapter = adapter();
    doThrow(new AmqpException("ngừng"))
        .when(broker)
        .send(anyString(), anyString(), any(Message.class));
    adapter.changed(UUID.fromString(chat.id()), new UserId(chat.a().id()));

    adapter.publish();
    reset(broker);
    adapter.publish();

    verify(broker, never()).send(anyString(), anyString(), any(Message.class));
  }
}
