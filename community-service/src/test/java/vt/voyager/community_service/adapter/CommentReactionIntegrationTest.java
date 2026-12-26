package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-016, TC-017, TC-018, TC-024, TC-041 cho cảm xúc với bình luận. */
class CommentReactionIntegrationTest extends CommentTestSupport {
  private static final String[] KINDS = {"LIKE", "LOVE", "HAHA", "WOW", "SAD", "ANGRY"};

  private final String tap = "test.post." + UUID.randomUUID();
  private final List<JsonNode> seen = new ArrayList<>();

  @BeforeEach
  void tap() {
    rabbit.execute(
        channel -> {
          channel.exchangeDeclare("voyager.community", "topic", true);
          channel.queueDeclare(tap, false, false, false, null);
          channel.queueBind(tap, "voyager.community", "post.reaction.changed");
          return null;
        });
  }

  @AfterEach
  void untap() {
    rabbit.execute(channel -> channel.queueDelete(tap));
  }

  private List<JsonNode> events(UUID comment) {
    for (var message = rabbit.receive(tap); message != null; message = rabbit.receive(tap)) {
      seen.add(json.readTree(message.getBody()));
    }
    return seen.stream()
        .map(it -> it.path("payload"))
        .filter(it -> it.path("commentId").asString("").equals(comment.toString()))
        .toList();
  }

  private HttpResponse<String> react(Member me, UUID comment, String kind) {
    return send(
        "PUT",
        COMMENTS + "/" + comment + "/reaction",
        me.token(),
        "{\"kind\":\"" + kind + "\"}");
  }

  private HttpResponse<String> unreact(Member me, UUID comment) {
    return call("DELETE", COMMENTS + "/" + comment + "/reaction", me.token());
  }

  private HttpResponse<String> reactors(Member me, UUID comment, String query) {
    return call("GET", COMMENTS + "/" + comment + "/reactions" + query, me.token());
  }

  private long reactions(UUID target) {
    return jdbc.queryForObject(
        "select count(*) from reactions where target_id = ?", Long.class, target);
  }

  private long counted(UUID comment) {
    return jdbc.queryForObject(
        "select like_count + love_count + haha_count + wow_count + sad_count + angry_count"
            + " from post_comments where id = ?",
        Long.class,
        comment);
  }

  @Test
  void settingChangingAndTakingAwayCountOnTheCommentOnlyAndEveryViewShowsMine() {
    var a = named("An");
    var b = named("Bình");
    var post = openPost(a);
    var id = said(b, post, null, "chữ");

    var liked = react(b, id, "LIKE");
    assertThat(liked.statusCode()).isEqualTo(200);
    assertThat(body(liked).path("total").asInt()).isEqualTo(1);
    assertThat(body(liked).path("mine").asString()).isEqualTo("LIKE");
    assertThat(react(b, id, "LIKE").body()).isEqualTo(liked.body());
    var loved = body(react(b, id, "LOVE"));
    assertThat(loved.path("counts").path("LOVE").asInt()).isEqualTo(1);
    assertThat(loved.path("total").asInt()).isEqualTo(1);

    assertThat(body(one(b, id)).path("comment").path("reactions").path("mine").asString())
        .isEqualTo("LOVE");
    var listed = body(roots(b, post, "")).path("items").get(0).path("reactions");
    assertThat(listed.path("mine").asString()).isEqualTo("LOVE");
    assertThat(listed.path("total").asInt()).isEqualTo(1);
    assertThat(body(edit(b, id, 1, "sửa")).path("reactions").path("mine").asString())
        .isEqualTo("LOVE");
    assertThat(body(one(a, id)).path("comment").path("reactions").path("mine").isNull()).isTrue();
    assertThat(body(view(b, post)).path("reactions").path("total").asInt(-1)).isZero();

    assertThat(body(unreact(b, id)).path("total").asInt(-1)).isZero();
    assertThat(body(unreact(b, id)).path("mine").isNull()).isTrue();
    assertThat(reactions(id)).isZero();
    assertThat(counted(id)).isZero();
    assertThat(
            jdbc.queryForObject(
                "select revision from post_comments where id = ?", Long.class, id))
        .isEqualTo(3);
  }

  @Test
  void badKindIs400AndWhatMayNotBeSeenOrOnlyReadIs404() {
    var a = named("An");
    var b = named("Bình");
    var post = openPost(a);
    var id = said(b, post, null, "chữ");
    var moderator = moderator();
    USERS.block(a.id(), moderator.id());

    var bad = react(b, id, "BOO");
    assertThat(bad.statusCode()).isEqualTo(400);
    assertThat(body(bad).path("field").asString()).isEqualTo("kind");
    for (var refused :
        List.of(
            react(b, UUID.randomUUID(), "BOO"),
            react(moderator, id, "BOO"),
            unreact(moderator, id),
            reactors(b, UUID.randomUUID(), "?size=51"))) {
      assertThat(refused.statusCode()).isEqualTo(404);
      assertThat(code(refused)).isEqualTo("COMMENT_UNAVAILABLE");
    }
    assertThat(reactors(moderator, id, "").statusCode()).isEqualTo(200);
    assertThat(reactors(b, id, "?size=51").statusCode()).isEqualTo(400);
    assertThat(reactions(id)).isZero();
  }

  @Test
  void thePeopleListMissesBlockedAndLockedAndKeepsTheTrueNumbers() {
    var a = named("An");
    var me = named("Tôi");
    var id = said(a, openPost(a), null, "chữ");
    var people =
        IntStream.range(0, 8)
            .mapToObj(
                i -> {
                  var person = named("Người " + i);
                  assertThat(react(person, id, KINDS[i % 6]).statusCode()).isEqualTo(200);
                  return person;
                })
            .toList();
    USERS.block(me.id(), people.get(1).id());
    USERS.lock(people.get(5).id());
    var expected =
        people.reversed().stream()
            .filter(it -> it != people.get(1) && it != people.get(5))
            .map(it -> it.id().toString())
            .toList();

    var shown = new ArrayList<String>();
    String cursor = null;
    do {
      var page =
          body(reactors(me, id, "?size=4" + (cursor == null ? "" : "&cursor=" + cursor)));
      assertThat(page.path("total").asInt()).isEqualTo(8);
      page.path("items")
          .forEach(it -> shown.add(it.path("person").path("userId").asString()));
      cursor = page.path("nextCursor").isNull() ? null : page.path("nextCursor").asString();
    } while (cursor != null);

    assertThat(shown).containsExactlyElementsOf(expected);
    assertThat(body(reactors(me, id, "?kind=LOVE")).path("items").size()).isEqualTo(1);
  }

  @Test
  void theWriterHearsOfAppearingAndLeavingWhileHeMayStillSeeTheComment() {
    var a = named("An");
    var b = named("Bình");
    var c = named("Chi");
    var d = named("Dũng");
    var post = stored(a, PostVisibility.FRIENDS);
    USERS.befriend(a.id(), b.id());
    USERS.befriend(a.id(), c.id());
    USERS.befriend(a.id(), d.id());
    var id = said(b, post, null, "của B");

    react(c, id, "LIKE");
    react(c, id, "LOVE");
    unreact(c, id);
    react(b, id, "LIKE");

    await(() -> events(id).size() >= 2);
    pause(500);
    var sent = events(id);
    assertThat(sent).hasSize(2);
    for (var payload : sent) {
      assertThat(payload.path("postId").asString()).isEqualTo(post.toString());
      assertThat(payload.path("ownerId").asString()).isEqualTo(b.id().toString());
      assertThat(payload.path("actorId").asString()).isEqualTo(c.id().toString());
    }
    assertThat(sent)
        .extracting(it -> it.path("present").asBoolean() + " " + it.path("revision").asLong())
        .containsExactlyInAnyOrder("true 1", "false 3");

    // Người viết không còn là bạn của chủ bài: không xem được bài nữa nên không được báo.
    var other = said(b, post, null, "thứ hai");
    var third = said(c, post, null, "của C");
    USERS.unfriend(a.id(), b.id());
    redis.delete("community:circle:" + b.id());
    redis.delete("community:circle:" + a.id());
    assertThat(react(d, other, "LIKE").statusCode()).isEqualTo(200);
    // Chặn nhau với người làm: người làm không thấy bình luận, không có event.
    USERS.block(c.id(), d.id());
    redis.delete("community:circle:" + d.id());
    redis.delete("community:circle:" + c.id());
    assertThat(react(d, third, "LIKE").statusCode()).isEqualTo(404);
    pause(1500);
    assertThat(events(other)).isEmpty();
    assertThat(events(third)).isEmpty();
  }

  @Test
  void takingAwayIsAnnouncedEvenWhenTheWriterMayNoLongerSeeThePost() {
    var a = named("An");
    var w = named("Vy");
    var x = named("Xuân");
    USERS.befriend(a.id(), x.id());
    var post = openPost(a);
    var id = said(w, post, null, "của W");
    assertThat(react(x, id, "LIKE").statusCode()).isEqualTo(200);

    assertThat(edit(a, post, change(1, "chỉ bạn bè", "FRIENDS")).statusCode()).isEqualTo(200);
    assertThat(unreact(x, id).statusCode()).isEqualTo(200);

    await(() -> events(id).size() >= 2);
    pause(500);
    assertThat(events(id))
        .extracting(it -> it.path("present").asBoolean() + " " + it.path("revision").asLong())
        .containsExactlyInAnyOrder("true 1", "false 2");
  }

  @Test
  void postsAndCommentsShareTheSixtyActionsOfAMinute() {
    var a = named("An");
    var post = openPost(a);
    var id = said(a, post, null, "chữ");
    var start = Instant.parse("2026-12-26T00:00:00Z");
    CLOCK.pin(start);

    for (int i = 0; i < 30; i++) {
      assertThat(react(a, id, "LIKE").statusCode()).isEqualTo(200);
      assertThat(
              call("DELETE", POSTS + "/" + post + "/reaction", a.token()).statusCode())
          .isEqualTo(200);
    }
    var refused = react(a, id, "LOVE");

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(code(refused)).isEqualTo("REACTION_LIMIT");
    assertThat(body(refused).path("retryAt").asString())
        .isEqualTo(start.plusSeconds(60).toString());
  }

  @Test
  void deletingARootTakesTheReactionsOfTheWholeBranch() {
    var a = named("An");
    var post = openPost(a);
    var root = said(a, post, null, "gốc");
    var reply = said(a, post, root, "trả lời");
    var kept = said(a, post, null, "giữ");
    react(a, root, "LIKE");
    react(a, reply, "LOVE");
    react(a, kept, "WOW");

    assertThat(remove(a, root).statusCode()).isEqualTo(204);

    assertThat(reactions(root) + reactions(reply)).isZero();
    assertThat(reactions(kept)).isEqualTo(1);
  }

  @Test
  void reactingWhileTheBranchIsDeletedLeavesNothingBehind() throws Exception {
    var a = named("An");
    var b = named("Bình");
    var post = openPost(a);
    for (int round = 0; round < 50; round++) {
      CLOCK.advance(Duration.ofSeconds(31));
      var root = said(a, post, null, "gốc");
      var reply = said(a, post, root, "trả lời");

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> react(b, reply, "LIKE"), () -> remove(a, root)));

      assertThat(answers.get(0).statusCode()).as("vòng " + round).isIn(200, 404);
      assertThat(answers.get(1).statusCode()).as("vòng " + round).isEqualTo(204);
      assertThat(reactions(reply)).as("vòng " + round).isZero();
    }
  }

  @Test
  void sixtyRemainAfterAHundredSetAndFortyTakeBack() throws Exception {
    var a = named("An");
    var post = openPost(a);
    var id = said(a, post, null, "chữ");
    var people = IntStream.range(0, 100).mapToObj(i -> member()).toList();

    var set = new ArrayList<Callable<Integer>>();
    for (int i = 0; i < 100; i++) {
      var person = people.get(i);
      var kind = KINDS[i % 6];
      set.add(() -> react(person, id, kind).statusCode());
    }
    assertThat(together(set)).containsOnly(200);
    var back =
        people.subList(0, 40).stream()
            .<Callable<Integer>>map(person -> () -> unreact(person, id).statusCode())
            .toList();
    assertThat(together(back)).containsOnly(200);

    assertThat(reactions(id)).isEqualTo(60);
    assertThat(counted(id)).isEqualTo(60);
  }
}
