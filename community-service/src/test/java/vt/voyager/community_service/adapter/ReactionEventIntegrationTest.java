package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-024 phần cảm xúc: event {@code post.reaction.changed} và hàng của chuông. */
class ReactionEventIntegrationTest extends ReactionTestSupport {
  private final String tap = "test.post." + UUID.randomUUID();
  private final List<JsonNode> seen = new ArrayList<>();

  @BeforeEach
  void tap() {
    rabbit.execute(
        channel -> {
          channel.exchangeDeclare("voyager.community", "topic", true);
          channel.queueDeclare(tap, false, false, false, null);
          channel.queueBind(tap, "voyager.community", "post.#");
          return null;
        });
  }

  @AfterEach
  void untap() {
    rabbit.execute(channel -> channel.queueDelete(tap));
  }

  private List<JsonNode> events(UUID post) {
    for (var message = rabbit.receive(tap); message != null; message = rabbit.receive(tap)) {
      seen.add(json.readTree(message.getBody()));
    }
    return seen.stream()
        .filter(it -> it.path("payload").path("postId").asString("").equals(post.toString()))
        .toList();
  }

  @Test
  void onlyAppearingAndLeavingAreAnnouncedToSomebodyElseWithIdsOnly() {
    var a = named("An");
    var b = named("Bình");
    var post = stored(a, PostVisibility.PUBLIC);

    react(b, post, "LIKE");
    react(b, post, "LIKE");
    react(b, post, "LOVE");
    unreact(b, post);
    unreact(b, post);
    react(a, post, "LIKE");
    unreact(a, post);
    react(b, post, "WOW");

    await(() -> events(post).size() >= 3);
    pause(500);
    var sent = events(post);
    assertThat(sent).hasSize(3);
    for (var event : sent) {
      assertThat(event.path("type").asString()).isEqualTo("post.reaction.changed");
      var payload = event.path("payload");
      assertThat(payload.propertyNames())
          .containsExactlyInAnyOrder(
              "postId", "commentId", "ownerId", "actorId", "present", "revision");
      assertThat(payload.path("commentId").isNull()).isTrue();
      assertThat(payload.path("ownerId").asString()).isEqualTo(a.id().toString());
      assertThat(payload.path("actorId").asString()).isEqualTo(b.id().toString());
    }
    assertThat(sent)
        .extracting(
            it ->
                it.path("payload").path("present").asBoolean()
                    + " "
                    + it.path("payload").path("revision").asLong())
        .containsExactlyInAnyOrder("true 1", "false 3", "true 6");
  }

  @Test
  void theEventWaitsInTheQueueOfTheBellEvenIfThatServiceNeverRan() {
    // Khai lại đúng tham số của notification-service: khác đi thì broker từ chối.
    assertThatCode(
            () ->
                rabbit.execute(
                    channel ->
                        channel.queueDeclare(
                            "notification.post.q",
                            true,
                            false,
                            false,
                            Map.of(
                                "x-dead-letter-exchange", "",
                                "x-dead-letter-routing-key", "notification.post.q.dlq"))))
        .doesNotThrowAnyException();
    rabbit.execute(channel -> channel.queuePurge("notification.post.q"));
    var a = named("An");
    var post = stored(a, PostVisibility.PUBLIC);

    react(named("Bình"), post, "LIKE");

    await(() -> ready("notification.post.q") >= 1);
  }

  @Test
  void aReactionThatCannotBeAnnouncedIsNotStored() {
    var a = named("An");
    var post = stored(a, PostVisibility.PUBLIC);
    jdbc.execute(
        "create function refuse_post_event() returns trigger language plpgsql as"
            + " $$ begin raise exception 'test'; end $$");
    jdbc.execute(
        "create trigger refuse_post_event before insert on outbox_events for each row"
            + " when (new.payload like '%"
            + post
            + "%') execute function refuse_post_event()");
    try {
      assertThat(react(named("Bình"), post, "LIKE").statusCode()).isNotEqualTo(200);
    } finally {
      jdbc.execute("drop trigger refuse_post_event on outbox_events");
      jdbc.execute("drop function refuse_post_event");
    }

    assertThat(rows(post)).isZero();
    assertThat(counted(post)).isZero();
  }
}
