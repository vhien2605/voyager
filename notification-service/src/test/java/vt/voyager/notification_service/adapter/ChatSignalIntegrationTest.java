package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.MessageListenerContainer;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;

/** TC-009 của M19: event chat thành tín hiệu WebSocket, không lưu gì. */
@ExtendWith(OutputCaptureExtension.class)
class ChatSignalIntegrationTest extends RealtimeTestSupport {
  private static final String EXCHANGE = "voyager.community";
  private static final String QUEUE = "notification.chat.q";

  @Autowired RabbitListenerEndpointRegistry listeners;
  @Autowired DataSource database;

  private final UUID conversation = UUID.randomUUID();
  private Member an;
  private Member binh;
  private Tab anTab;
  private Tab binhTab;
  private Tab binhOtherTab;
  private Tab chiTab;

  @BeforeEach
  void openTabs() {
    an = member("An");
    binh = member("Bình");
    anTab = ready(an);
    binhTab = ready(binh);
    binhOtherTab = ready(binh);
    chiTab = ready(member("Chi"));
  }

  @Test
  void eachEventReachesEveryTabOfItsRecipientsWithOnlyTheContractFields() {
    var receipts =
        "[{\"userId\":\"%s\",\"deliveredSeq\":7,\"readSeq\":6},"
                .formatted(an.id())
            + "{\"userId\":\"%s\",\"deliveredSeq\":5,\"readSeq\":5}]".formatted(binh.id());

    publish("chat.message.created", "\"conversationId\":\"%s\",\"seq\":7".formatted(conversation), an, binh);
    publish("chat.message.changed", "\"conversationId\":\"%s\",\"seq\":3".formatted(conversation), binh);
    publish("chat.conversation.changed", "\"conversationId\":\"%s\"".formatted(conversation), an);
    publish(
        "chat.receipts.changed",
        "\"conversationId\":\"%s\",\"receipts\":%s".formatted(conversation, receipts),
        an,
        binh);

    await(() -> anTab.messages.size() >= 3 && binhTab.messages.size() >= 3);
    await(() -> binhOtherTab.messages.size() >= 3);
    pause(300);

    var created = data("\"conversationId\":\"%s\",\"seq\":7".formatted(conversation));
    var changed = data("\"conversationId\":\"%s\",\"seq\":3".formatted(conversation));
    var muted = data("\"conversationId\":\"%s\"".formatted(conversation));
    var read = data("\"conversationId\":\"%s\",\"receipts\":%s".formatted(conversation, receipts));
    assertThat(received(anTab))
        .containsExactlyInAnyOrder(
            Map.entry("chat.message", created),
            Map.entry("chat.conversation", muted),
            Map.entry("chat.receipts", read));
    for (var tab : List.of(binhTab, binhOtherTab)) {
      assertThat(received(tab))
          .containsExactlyInAnyOrder(
              Map.entry("chat.message", created),
              Map.entry("chat.changed", changed),
              Map.entry("chat.receipts", read));
    }
    assertThat(chiTab.messages).isEmpty();
    for (var message : anTab.messages) {
      assertThat(message.propertyNames()).containsExactlyInAnyOrder("v", "type", "id", "at", "data");
      assertThat(message.get("v").asInt()).isEqualTo(1);
    }
    assertThat(jdbc.queryForObject("select count(*) from notifications", Integer.class)).isZero();
    assertThat(processed()).isZero();
  }

  /** TC-002: tin nhắn nay phát từ messaging-service. */
  @Test
  void aSignalFromTheMessagingExchangeReachesTheSocket() {
    var id = "\"conversationId\":\"%s\",\"seq\":1".formatted(conversation);
    var body =
        event("chat.message.created", id + ",\"recipientIds\":[\"%s\"]".formatted(binh.id()));

    rabbit.send(
        "voyager.messaging",
        "chat.message.created",
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .build());

    await(() -> !binhTab.messages.isEmpty());
    assertThat(received(binhTab)).containsExactly(Map.entry("chat.message", data(id)));
  }

  @Test
  void anExtraFieldIsAcceptedAndNotPassedOn() {
    publishRaw(
        "chat.receipts.changed",
        "{\"eventId\":\"%s\",\"type\":\"chat.receipts.changed\",\"version\":1,\"occurredAt\":\"%s\",\"extra\":1,"
                .formatted(UUID.randomUUID(), Instant.now())
            + "\"payload\":{\"conversationId\":\"%s\",\"text\":\"lộ\",\"recipientIds\":[\"%s\"],"
                .formatted(conversation, binh.id())
            + "\"receipts\":[{\"userId\":\"%s\",\"deliveredSeq\":2,\"readSeq\":1,\"name\":\"lộ\"}]}}"
                .formatted(an.id()));

    await(() -> !binhTab.messages.isEmpty());

    assertThat(binhTab.messages.getFirst().get("data"))
        .isEqualTo(
            data(
                "\"conversationId\":\"%s\",\"receipts\":[{\"userId\":\"%s\",\"deliveredSeq\":2,\"readSeq\":1}]"
                    .formatted(conversation, an.id())));
  }

  @Test
  void aMalformedEventIsDroppedWithoutItsContentAndTheNextOneArrives(CapturedOutput output) {
    var secret = "noi-dung-bi-mat";
    var id = "\"conversationId\":\"%s\"".formatted(conversation);
    var to = "\"recipientIds\":[\"%s\"]".formatted(binh.id());
    var broken =
        Stream.of(
                Map.entry("chat.message.created", "{\"type\":\"chat.message.created\"}"),
                Map.entry("chat.message.created", event("chat.message.created", id + ",\"seq\":\"7\"," + to)),
                Map.entry("chat.message.created", event("chat.message.created", id + ",\"seq\":7.5," + to)),
                Map.entry("chat.message.changed", event("chat.message.changed", id + "," + to)),
                Map.entry(
                    "chat.conversation.changed",
                    event("chat.conversation.changed", "\"conversationId\":\"" + secret + "\"," + to)),
                // Một người nhận sai thì không ai nhận, kể cả người đứng trước.
                Map.entry(
                    "chat.conversation.changed",
                    event(
                        "chat.conversation.changed",
                        id + ",\"recipientIds\":[\"%s\",\"%s\"]".formatted(binh.id(), secret))),
                Map.entry(
                    "chat.conversation.changed",
                    event("chat.conversation.changed", id + ",\"recipientIds\":\"" + binh.id() + "\"")),
                Map.entry(
                    "chat.receipts.changed",
                    event("chat.receipts.changed", id + ",\"receipts\":{}," + to)),
                Map.entry(
                    "chat.receipts.changed",
                    event(
                        "chat.receipts.changed",
                        id
                            + ",\"receipts\":[{\"userId\":\"%s\",\"deliveredSeq\":2,\"readSeq\":\"1\"}],"
                                .formatted(an.id())
                            + to)),
                Map.entry("chat.message.created", secret + " không phải JSON"))
            .toList();
    broken.forEach(it -> publishRaw(it.getKey(), it.getValue()));
    publishRaw("chat.typing.started", event("chat.typing.started", id + "," + to));
    publish("chat.message.created", id + ",\"seq\":9", binh);

    await(() -> !binhTab.messages.isEmpty() && ready(QUEUE) == 0);
    pause(300);

    assertThat(received(binhTab))
        .containsExactly(Map.entry("chat.message", data(id + ",\"seq\":9")));
    assertThat(output.getAll()).doesNotContain(secret);
    assertThat(output.getAll().split("Bỏ event chat sai định dạng", -1)).hasSize(broken.size() + 1);
    assertThat(output.getAll().split("chat.typing.started", -1)).hasSize(2);
  }

  @Test
  void theQueueKeepsASignalForSixtySecondsAndHasNoDeadLetterQueue() {
    // Khai lại với đúng tham số thì qua; khác một tham số (kể cả DLX) thì broker từ chối.
    assertThatCode(
            () ->
                rabbit.execute(
                    channel -> {
                      // Phải có sẵn: chỉ khai lại thì test tự tạo ra hàng đợi của chính nó.
                      channel.queueDeclarePassive(QUEUE);
                      channel.exchangeDeclare(EXCHANGE, "topic", true);
                      return channel.queueDeclare(
                          QUEUE, true, false, false, Map.of("x-message-ttl", 60_000));
                    }))
        .doesNotThrowAnyException();
  }

  @Test
  void aSignalThatWaitedLongerThanAMinuteIsNotPushed() {
    var consumer = chatConsumer();
    consumer.stop();
    try {
      await(() -> consumers() == 0);
      publish("chat.message.created", "\"conversationId\":\"%s\",\"seq\":1".formatted(conversation), binh);
      await(() -> ready(QUEUE) == 1);
      pause(Duration.ofSeconds(70).toMillis());
    } finally {
      consumer.start();
    }
    publish("chat.message.created", "\"conversationId\":\"%s\",\"seq\":2".formatted(conversation), binh);

    await(() -> !binhTab.messages.isEmpty());
    pause(500);

    assertThat(binhTab.messages).extracting(it -> it.get("data").get("seq").asInt()).containsExactly(2);
  }

  @Test
  void aBellEventThatIsStuckDoesNotHoldUpChatSignals() throws Exception {
    try (Connection lock = database.getConnection()) {
      lock.setAutoCommit(false);
      try (var statement = lock.createStatement()) {
        statement.execute("lock table inbox_messages in access exclusive mode");
      }
      try {
        // Nhiều hơn số consumer, nên mọi consumer của chuông đều đang chờ khoá.
        for (int i = 0; i < 8; i++) {
          send(followed(member("Fan " + i), an, Instant.now()));
        }
        await(() -> waitingForLock() >= 4);

        publish("chat.message.created", "\"conversationId\":\"%s\",\"seq\":4".formatted(conversation), binh);

        await(() -> !binhTab.messages.isEmpty());
      } finally {
        lock.rollback();
      }
    }
    await(() -> processed() == 8);
  }

  private Tab ready(Member me) {
    var tab = open(me);
    await(() -> !tab.snapshots().isEmpty());
    return tab;
  }

  private int waitingForLock() {
    return jdbc.queryForObject(
        "select count(*) from pg_stat_activity where wait_event_type = 'Lock'", Integer.class);
  }

  private AbstractMessageListenerContainer chatConsumer() {
    return listeners.getListenerContainers().stream()
        .map(AbstractMessageListenerContainer.class::cast)
        .filter(it -> Set.of(it.getQueueNames()).contains(QUEUE))
        .findFirst()
        .orElseThrow(() -> new AssertionError("chưa có consumer cho " + QUEUE));
  }

  private long consumers() {
    return rabbit.execute(channel -> channel.consumerCount(QUEUE));
  }

  private static String event(String type, String payload) {
    return "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,\"occurredAt\":\"%s\",\"payload\":{%s}}"
        .formatted(UUID.randomUUID(), type, Instant.now(), payload);
  }

  private void publish(String type, String fields, Member... recipients) {
    var ids = Stream.of(recipients).map(it -> "\"" + it.id() + "\"").toList();
    publishRaw(type, event(type, fields + ",\"recipientIds\":[" + String.join(",", ids) + "]"));
  }

  private void publishRaw(String type, String body) {
    rabbit.send(
        EXCHANGE,
        type,
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .build());
  }

  private JsonNode data(String fields) {
    return json.readTree("{" + fields + "}");
  }

  private static List<Map.Entry<String, JsonNode>> received(Tab tab) {
    return tab.messages.stream()
        .map(it -> Map.entry(it.get("type").asString(), it.get("data")))
        .toList();
  }

  private static void pause(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }
}
