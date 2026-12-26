package vt.voyager.messaging_service.adapter;

import org.bson.Document;
import java.util.Date;
import java.util.stream.IntStream;
import java.util.regex.Pattern;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import vt.voyager.messaging_service.adapter.outbound.messaging.RabbitOutboxRelay;

/** TC-009 phần phát: phong bì, nội dung và lúc phát của từng event. */
class ChatEventsIntegrationTest extends ApiTestSupport {
  @Autowired RabbitOutboxRelay relay;
  private ChatEvents events;

  @BeforeEach
  void tap() {
    events = new ChatEvents(rabbit);
  }

  @AfterEach
  void untap() {
    events.close();
  }

  private static List<String> strings(JsonNode array) {
    var values = new ArrayList<String>();
    array.forEach(it -> values.add(it.asString()));
    return values;
  }

  private long outbox() {
    return collection("outbox").countDocuments();
  }

  private static void assertEnvelope(JsonNode event, String type) {
    assertThat(event.propertyNames())
        .containsExactlyInAnyOrder(
            "eventId", "type", "version", "occurredAt", "source", "payload");
    assertThat(event.path("source").asString()).isEqualTo("messaging-service");
    assertThat(UUID.fromString(event.path("eventId").asString())).isNotNull();
    assertThat(event.path("type").asString()).isEqualTo(type);
    assertThat(event.path("version").asInt()).isEqualTo(1);
    assertThat(Instant.parse(event.path("occurredAt").asString()))
        .isBetween(Instant.now().minusSeconds(60), Instant.now().plusSeconds(5));
  }

  @Test
  void oneStoredMessageAnnouncesItselfOnceToAllMembersWithoutItsText() {
    var chat = chat();
    var clientId = UUID.randomUUID();

    assertThat(post(chat.a(), chat.id(), clientId, "nội dung kín").statusCode()).isEqualTo(201);
    assertThat(post(chat.a(), chat.id(), clientId, "nội dung kín").statusCode()).isEqualTo(200);
    post(chat.a(), chat.id(), "tin hai");

    await(() -> events.of(chat.id()).size() >= 2);
    pause(500);
    var sent = events.of(chat.id());
    assertThat(sent).hasSize(2);
    var event = sent.getFirst();
    assertEnvelope(event, "chat.message.created");
    var payload = event.path("payload");
    assertThat(payload.propertyNames())
        .containsExactlyInAnyOrder("conversationId", "seq", "recipientIds");
    assertThat(sent).extracting(it -> it.path("payload").path("seq").asLong()).contains(1L, 2L);
    assertThat(strings(payload.path("recipientIds")))
        .containsExactlyInAnyOrder(chat.a().id().toString(), chat.b().id().toString());
    assertThat(sent.toString()).doesNotContain("nội dung kín", "An", "Bình");
    await(() -> outbox() == 0);
  }

  @Test
  void mutingAnnouncesOnlyAChangeAndOnlyToTheCaller() {
    var chat = chat();

    assertThat(mute(chat.b(), chat.id(), true).statusCode()).isEqualTo(204);
    assertThat(mute(chat.b(), chat.id(), true).statusCode()).isEqualTo(204);

    await(() -> !events.of(chat.id()).isEmpty());
    pause(500);
    assertThat(events.of(chat.id())).hasSize(1);
    var event = events.of(chat.id()).getFirst();
    assertEnvelope(event, "chat.conversation.changed");
    assertThat(event.path("payload").propertyNames())
        .containsExactlyInAnyOrder("conversationId", "recipientIds");
    assertThat(strings(event.path("payload").path("recipientIds")))
        .containsExactly(chat.b().id().toString());

    mute(chat.b(), chat.id(), false);
    await(() -> events.of(chat.id()).size() == 2);
  }

  @Test
  void twoTabsMutingTogetherAnnounceOneChange() throws Exception {
    var chats = new ArrayList<Chat>();
    for (int round = 0; round < 50; round++) {
      var chat = chat();
      chats.add(chat);

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> mute(chat.b(), chat.id(), true), () -> mute(chat.b(), chat.id(), true)));

      assertThat(answers).extracting(HttpResponse::statusCode).containsOnly(204);
    }

    await(() -> outbox() == 0);
    for (int round = 0; round < chats.size(); round++) {
      assertThat(events.of(chats.get(round).id())).as("vòng " + round).hasSize(1);
    }
  }

  @Test
  void twoRelaysAtOnceSendEveryEventOnce() throws Exception {
    var conversation = UUID.randomUUID().toString();
    for (int round = 0; round < 50; round++) {
      collection("outbox")
          .insertMany(
              IntStream.rangeClosed(1, 5)
                  .mapToObj(
                      n ->
                          new Document("_id", UUID.randomUUID())
                              .append("type", "chat.message.created")
                              .append(
                                  "payload",
                                  "{\"conversationId\":\"%s\",\"seq\":%d}"
                                      .formatted(conversation, n))
                              .append("createdAt", new Date()))
                  .toList());

      together(List.<Callable<Object>>of(this::relayNow, this::relayNow));

      await(() -> outbox() == 0);
      assertThat(events.of(conversation)).as("vòng " + round).hasSize((round + 1) * 5);
    }
  }

  private Object relayNow() {
    return ReflectionTestUtils.invokeMethod(relay, "relay");
  }

  private void validate(Document validator) {
    mongo.executeCommand(new Document("collMod", "outbox").append("validator", validator));
  }

  @Test
  void anEventThatCannotBeStoredTakesTheMessageWithIt() {
    var chat = chat();
    // Như trigger từ chối: validator của collection chặn event mang mã cuộc trò chuyện này.
    validate(new Document("payload", new Document("$not", Pattern.compile(chat.id()))));
    try {
      assertThat(post(chat.a(), chat.id(), "không lưu được").statusCode()).isNotEqualTo(201);
      assertThat(mute(chat.a(), chat.id(), true).statusCode()).isNotEqualTo(204);
    } finally {
      validate(new Document());
    }

    assertThat(count("messages", chat.id())).isZero();
    assertThat(body(view(chat.a(), chat.id())).path("muted").asBoolean()).isFalse();
    pause(500);
    assertThat(events.of(chat.id())).isEmpty();
  }

  @Test
  void theQueueOfNotificationServiceIsDeclaredAsAgreed() {
    var chat = chat();
    // Khai lại với đúng tham số trong hợp đồng: khác đi thì broker từ chối.
    assertThatCode(
            () ->
                rabbit.execute(
                    channel -> {
                      channel.exchangeDeclare("voyager.messaging", "topic", true);
                      return channel.queueDeclare(
                          "notification.chat.q",
                          true,
                          false,
                          false,
                          Map.of("x-message-ttl", 60000));
                    }))
        .doesNotThrowAnyException();
    rabbit.execute(channel -> channel.queuePurge("notification.chat.q"));

    post(chat.a(), chat.id(), "tới hàng của notification-service");

    await(() -> ready("notification.chat.q") >= 1);
  }
}
