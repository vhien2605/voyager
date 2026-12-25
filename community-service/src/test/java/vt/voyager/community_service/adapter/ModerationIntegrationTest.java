package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.application.port.inbound.ModerationPort;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-023: kiểm duyệt viên gỡ bài (FR-018, FR-019, EC-013). */
class ModerationIntegrationTest extends PostTestSupport {
  private static final String REMOVE = "/api/moderation/posts/";
  private static final String EVENT = "post.content.removed";

  @Autowired RabbitTemplate rabbit;
  @Autowired ModerationPort moderation;
  @Autowired TransactionTemplate transactions;

  private final String queue = "test.removed." + UUID.randomUUID();
  private final List<JsonNode> seen = new ArrayList<>();

  @BeforeEach
  void tap() {
    rabbit.execute(
        channel -> {
          channel.exchangeDeclare("voyager.community", "topic", true);
          channel.queueDeclare(queue, true, false, false, null);
          channel.queueBind(queue, "voyager.community", EVENT);
          return null;
        });
  }

  @AfterEach
  void untap() {
    rabbit.execute(channel -> channel.queueDelete(queue));
  }

  /** Event gỡ của nội dung này, sau khi outbox đã phát hết. */
  private List<JsonNode> events(UUID contentId) {
    await(() -> jdbc.queryForObject("select count(*) from outbox_events", Long.class) == 0);
    for (var message = rabbit.receive(queue, 200);
        message != null;
        message = rabbit.receive(queue, 200)) {
      seen.add(json.readTree(message.getBody()));
    }
    return seen.stream()
        .filter(it -> it.path("payload").path("contentId").asString().equals(contentId.toString()))
        .toList();
  }

  private List<Map<String, Object>> removals(UUID contentId) {
    return jdbc.queryForList("select * from content_removals where content_id = ?", contentId);
  }

  private HttpResponse<String> remove(Member me, UUID postId) {
    return call("DELETE", REMOVE + postId, me.token());
  }

  private long rows(UUID postId) {
    return jdbc.queryForObject("select count(*) from posts where id = ?", Long.class, postId);
  }

  @Test
  void removingAnotherPersonsPostLeavesOneRowAndOneEventWithoutItsText() {
    var author = named("An");
    var moderator = moderator();
    var id = stored(author, PostVisibility.PUBLIC);
    var written =
        jdbc.queryForObject("select created_at from posts where id = ?", Timestamp.class, id);

    var response = remove(moderator, id);

    assertThat(response.statusCode()).isEqualTo(204);
    assertThat(response.body()).isEmpty();
    assertThat(view(author, id).statusCode()).isEqualTo(404);
    assertThat(removals(id)).hasSize(1);
    var row = removals(id).getFirst();
    assertThat(row.keySet())
        .containsExactlyInAnyOrder(
            "id", "moderator_id", "author_id", "content_kind", "content_id", "content_at",
            "removed_at");
    assertThat(row.get("moderator_id")).isEqualTo(moderator.id());
    assertThat(row.get("author_id")).isEqualTo(author.id());
    assertThat(row.get("content_kind")).isEqualTo("POST");
    assertThat(row.get("content_at")).isEqualTo(written);
    assertThat(((Timestamp) row.get("removed_at")).toInstant())
        .isBetween(CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(5));

    assertThat(events(id)).hasSize(1);
    var event = events(id).getFirst();
    assertThat(event.path("type").asString()).isEqualTo(EVENT);
    var payload = event.path("payload");
    assertThat(payload.propertyNames())
        .containsExactlyInAnyOrder("recipientId", "contentKind", "contentId", "contentAt");
    assertThat(payload.path("recipientId").asString()).isEqualTo(author.id().toString());
    assertThat(payload.path("contentKind").asString()).isEqualTo("POST");
    assertThat(java.time.Instant.parse(payload.path("contentAt").asString()))
        .isEqualTo(written.toInstant());
    assertThat(event.toString()).doesNotContain(moderator.id().toString(), "bài PUBLIC");
  }

  @Test
  void removingOnesOwnPostLeavesARowAndTellsNobody() {
    var moderator = moderator();
    var id = stored(moderator, PostVisibility.ONLY_ME);

    assertThat(remove(moderator, id).statusCode()).isEqualTo(204);

    assertThat(rows(id)).isZero();
    assertThat(removals(id)).hasSize(1);
    assertThat(events(id)).isEmpty();
  }

  @Test
  void whatIsAlreadyGoneIsNotFoundAndLeavesNothingMore() {
    var moderator = moderator();
    var id = stored(named("An"), PostVisibility.PUBLIC);
    remove(moderator, id);

    var again = remove(moderator, id);
    var unknown = UUID.randomUUID();

    assertThat(again.statusCode()).isEqualTo(404);
    assertThat(code(again)).isEqualTo("POST_UNAVAILABLE");
    assertThat(remove(moderator, unknown).body()).isEqualTo(again.body());
    assertThat(removals(id)).hasSize(1);
    assertThat(events(id)).hasSize(1);
    assertThat(removals(unknown)).isEmpty();
    assertThat(events(unknown)).isEmpty();
  }

  /** Role đứng trước mọi thứ: không lộ bài có hay không. */
  @Test
  void anOrdinaryUserIsForbiddenWhetherThePostExistsOrNot() {
    var author = named("An");
    var id = stored(author, PostVisibility.PUBLIC);

    for (var me : List.of(author, named("Lạ"))) {
      for (var target : List.of(id, UUID.randomUUID())) {
        var response = remove(me, target);
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(code(response)).isEqualTo("FORBIDDEN");
      }
    }

    assertThat(rows(id)).isEqualTo(1);
    assertThat(removals(id)).isEmpty();
    assertThat(events(id)).isEmpty();
  }

  @Test
  void aPostNarrowedBetweenTheCheckAndTheDeleteStays() {
    var author = named("An");
    var id = stored(author, PostVisibility.PUBLIC);
    var viewer = moderation.authorizePost(moderator().id(), id);
    edit(author, id, change(1, "riêng tư", "ONLY_ME"));

    assertThatThrownBy(
            () ->
                transactions.executeWithoutResult(status -> moderation.removePost(viewer, id)))
        .isInstanceOf(PostUnavailableException.class);

    assertThat(rows(id)).isEqualTo(1);
    assertThat(removals(id)).isEmpty();
  }

  @Test
  void twoModeratorsAndTheAuthorAtOnceRemoveOnceAndTellAtMostOnce() throws Exception {
    var author = named("An");
    var first = moderator();
    var second = moderator();
    var ids = new ArrayList<UUID>();
    var byModerator = new ArrayList<Boolean>();
    for (int round = 0; round < 50; round++) {
      var id = stored(author, PostVisibility.PUBLIC);
      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> remove(first, id), () -> remove(second, id), () -> delete(author, id)));

      assertThat(responses.stream().map(HttpResponse::statusCode).sorted().toList())
          .as("lần " + round)
          .containsExactly(204, 404, 404);
      assertThat(rows(id)).isZero();
      ids.add(id);
      byModerator.add(responses.get(2).statusCode() != 204);
    }
    for (int round = 0; round < ids.size(); round++) {
      int expected = byModerator.get(round) ? 1 : 0;
      assertThat(removals(ids.get(round))).as("lần " + round).hasSize(expected);
      assertThat(events(ids.get(round))).as("lần " + round).hasSize(expected);
    }
  }
}
