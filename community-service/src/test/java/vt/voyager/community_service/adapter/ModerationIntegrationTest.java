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

/** TC-023: kiểm duyệt viên gỡ bài và bình luận (FR-018, FR-019, EC-013). */
class ModerationIntegrationTest extends CommentTestSupport {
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
          channel.queueBind(queue, "voyager.community", "post.comment.deleted");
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

  private HttpResponse<String> removePost(Member me, UUID postId) {
    return call("DELETE", REMOVE + postId, me.token());
  }

  private long postRows(UUID postId) {
    return jdbc.queryForObject("select count(*) from posts where id = ?", Long.class, postId);
  }

  @Test
  void removingAnotherPersonsPostLeavesOneRowAndOneEventWithoutItsText() {
    var author = named("An");
    var moderator = moderator();
    var id = stored(author, PostVisibility.PUBLIC);
    var written =
        jdbc.queryForObject("select created_at from posts where id = ?", Timestamp.class, id);

    var response = removePost(moderator, id);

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

    assertThat(removePost(moderator, id).statusCode()).isEqualTo(204);

    assertThat(postRows(id)).isZero();
    assertThat(removals(id)).hasSize(1);
    assertThat(events(id)).isEmpty();
  }

  @Test
  void whatIsAlreadyGoneIsNotFoundAndLeavesNothingMore() {
    var moderator = moderator();
    var id = stored(named("An"), PostVisibility.PUBLIC);
    removePost(moderator, id);

    var again = removePost(moderator, id);
    var unknown = UUID.randomUUID();

    assertThat(again.statusCode()).isEqualTo(404);
    assertThat(code(again)).isEqualTo("POST_UNAVAILABLE");
    assertThat(removePost(moderator, unknown).body()).isEqualTo(again.body());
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
        var response = removePost(me, target);
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(code(response)).isEqualTo("FORBIDDEN");
      }
    }

    assertThat(postRows(id)).isEqualTo(1);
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

    assertThat(postRows(id)).isEqualTo(1);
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
                  () -> removePost(first, id), () -> removePost(second, id), () -> delete(author, id)));

      assertThat(responses.stream().map(HttpResponse::statusCode).sorted().toList())
          .as("lần " + round)
          .containsExactly(204, 404, 404);
      assertThat(postRows(id)).isZero();
      ids.add(id);
      byModerator.add(responses.get(2).statusCode() != 204);
    }
    for (int round = 0; round < ids.size(); round++) {
      int expected = byModerator.get(round) ? 1 : 0;
      assertThat(removals(ids.get(round))).as("lần " + round).hasSize(expected);
      assertThat(events(ids.get(round))).as("lần " + round).hasSize(expected);
    }
  }

  private HttpResponse<String> moderate(Member me, UUID commentId) {
    return call("DELETE", "/api/moderation/comments/" + commentId, me.token());
  }

  /** Mã của các bình luận mà bài báo là đã xoá, sau khi outbox phát hết. */
  private List<String> deleted(UUID post) {
    events(post);
    return seen.stream()
        .filter(it -> it.path("type").asString().equals("post.comment.deleted"))
        .filter(it -> it.path("payload").path("postId").asString().equals(post.toString()))
        .flatMap(it -> it.path("payload").path("commentIds").valueStream())
        .map(JsonNode::asString)
        .toList();
  }

  @Test
  void removingACommentLeavesOneRowOneNoticeAndTheSameTracesAsItsWritersDeletion() {
    var author = named("An");
    var writer = named("Bình");
    var moderator = moderator();
    var post = openPost(author);
    var kept = said(author, post, null, "ở lại");
    var id = said(writer, post, null, "chữ bị gỡ");
    var written =
        jdbc.queryForObject(
            "select created_at from post_comments where id = ?", Timestamp.class, id);

    var response = moderate(moderator, id);

    assertThat(response.statusCode()).isEqualTo(204);
    assertThat(one(writer, id).statusCode()).isEqualTo(404);
    assertThat(one(writer, kept).statusCode()).isEqualTo(200);
    assertThat(commentCount(post)).isEqualTo(1);
    assertThat(deleted(post)).containsExactly(id.toString());
    assertThat(removals(id)).hasSize(1);
    var row = removals(id).getFirst();
    assertThat(row.get("content_kind")).isEqualTo("COMMENT");
    assertThat(row.get("moderator_id")).isEqualTo(moderator.id());
    assertThat(row.get("author_id")).isEqualTo(writer.id());
    assertThat(row.get("content_at")).isEqualTo(written);
    assertThat(events(id)).hasSize(1);
    var payload = events(id).getFirst().path("payload");
    assertThat(payload.propertyNames())
        .containsExactlyInAnyOrder("recipientId", "contentKind", "contentId", "contentAt");
    assertThat(payload.path("recipientId").asString()).isEqualTo(writer.id().toString());
    assertThat(payload.path("contentKind").asString()).isEqualTo("COMMENT");
    assertThat(events(id).toString()).doesNotContain(moderator.id().toString(), "chữ bị gỡ");
  }

  @Test
  void removingARootTakesItsRepliesWithOneRowAndOneNotice() {
    var author = named("An");
    var writer = named("Bình");
    var post = openPost(author);
    var root = said(writer, post, null, "gốc");
    var first = said(author, post, root, "trả lời một");
    var second = said(writer, post, root, "trả lời hai");

    assertThat(moderate(moderator(), first).statusCode()).isEqualTo(204);
    assertThat(commentCount(post)).isEqualTo(2);
    assertThat(brokenBranches(post)).isZero();

    assertThat(moderate(moderator(), root).statusCode()).isEqualTo(204);

    assertThat(rows(post)).isZero();
    assertThat(commentCount(post)).isZero();
    assertThat(deleted(post))
        .containsExactlyInAnyOrder(first.toString(), root.toString(), second.toString());
    assertThat(removals(root)).hasSize(1);
    assertThat(removals(second)).isEmpty();
    assertThat(events(root)).hasSize(1);
    assertThat(events(second)).isEmpty();
  }

  @Test
  void removingOnesOwnCommentLeavesARowAndTellsNobody() {
    var moderator = moderator();
    // Đọc bình luận, kể cả của mình, cần người viết có trong user-service.
    USERS.name(moderator.id(), "Kiểm duyệt");
    var post = openPost(named("An"));
    var id = said(moderator, post, null, "của tôi");

    assertThat(moderate(moderator, id).statusCode()).isEqualTo(204);

    assertThat(removals(id)).hasSize(1);
    assertThat(events(id)).isEmpty();
  }

  @Test
  void anOrdinaryUserMayNotModerateACommentEvenOnTheirOwnPost() {
    var author = named("An");
    var post = openPost(author);
    var id = said(named("Bình"), post, null, "còn đó");

    for (var target : List.of(id, UUID.randomUUID())) {
      var response = moderate(author, target);
      assertThat(response.statusCode()).isEqualTo(403);
      assertThat(code(response)).isEqualTo("FORBIDDEN");
    }

    assertThat(rows(post)).isEqualTo(1);
    assertThat(removals(id)).isEmpty();
  }

  @Test
  void aCommentAlreadyGoneIsNotFoundAndLeavesNothingMore() {
    var post = openPost(named("An"));
    var id = said(named("Bình"), post, null, "một lần");
    moderate(moderator(), id);

    var again = moderate(moderator(), id);

    assertThat(again.statusCode()).isEqualTo(404);
    assertThat(code(again)).isEqualTo("COMMENT_UNAVAILABLE");
    assertThat(moderate(moderator(), UUID.randomUUID()).body()).isEqualTo(again.body());
    assertThat(removals(id)).hasSize(1);
    assertThat(events(id)).hasSize(1);
  }

  @Test
  void twoModeratorsAndTheWriterAtOnceRemoveACommentOnce() throws Exception {
    var first = moderator();
    var second = moderator();
    var post = openPost(named("An"));
    var ids = new ArrayList<UUID>();
    var byModerator = new ArrayList<Boolean>();
    for (int round = 0; round < 50; round++) {
      // Mỗi vòng một người viết, để không đụng giới hạn số bình luận của một người.
      var writer = named("Bình");
      var id = said(writer, post, null, "vòng " + round);
      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> moderate(first, id), () -> moderate(second, id), () -> remove(writer, id)));

      assertThat(responses.stream().map(HttpResponse::statusCode).sorted().toList())
          .as("lần " + round)
          .containsExactly(204, 404, 404);
      assertThat(commentCount(post)).isZero();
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
