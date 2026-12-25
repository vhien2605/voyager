package vt.voyager.community_service.adapter;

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
import vt.voyager.community_service.adapter.outbound.messaging.RabbitOutboxRelay;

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
    return jdbc.queryForObject("select count(*) from outbox_events", Long.class);
  }

  private static void assertEnvelope(JsonNode event, String type) {
    assertThat(event.propertyNames())
        .containsExactlyInAnyOrder("eventId", "type", "version", "occurredAt", "payload");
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
      jdbc.update(
          "insert into outbox_events (event_id, type, payload, created_at)"
              + " select gen_random_uuid(), 'chat.message.created',"
              + " '{\"conversationId\":\"' || ? || '\",\"seq\":' || n || '}', now()"
              + " from generate_series(1, 5) n",
          conversation);

      together(List.<Callable<Object>>of(this::relayNow, this::relayNow));

      await(() -> outbox() == 0);
      assertThat(events.of(conversation)).as("vòng " + round).hasSize((round + 1) * 5);
    }
  }

  private Object relayNow() {
    return ReflectionTestUtils.invokeMethod(relay, "relay");
  }

  @Test
  void anEventThatCannotBeStoredTakesTheMessageWithIt() {
    var chat = chat();
    jdbc.execute(
        "create function refuse_outbox() returns trigger language plpgsql as"
            + " $$ begin raise exception 'test'; end $$");
    jdbc.execute(
        "create trigger refuse_outbox before insert on outbox_events for each row"
            + " when (new.payload like '%"
            + chat.id()
            + "%') execute function refuse_outbox()");
    try {
      assertThat(post(chat.a(), chat.id(), "không lưu được").statusCode()).isNotEqualTo(201);
      assertThat(mute(chat.a(), chat.id(), true).statusCode()).isNotEqualTo(204);
    } finally {
      jdbc.execute("drop trigger refuse_outbox on outbox_events");
      jdbc.execute("drop function refuse_outbox");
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
                      channel.exchangeDeclare("voyager.community", "topic", true);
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
