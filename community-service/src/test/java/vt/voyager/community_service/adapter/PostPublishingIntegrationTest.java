package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-004, TC-005: bài mới và bài chia sẻ chỉ hiện khi đã vào chỉ mục. */
class PostPublishingIntegrationTest extends PublishingTestSupport {

  private record Cast(Member author, Member friend, Member stranger, Member moderator) {}

  private Cast cast() {
    var author = author();
    var friend = member();
    var stranger = member();
    var moderator = PostTestSupport.moderator();
    USERS.name(friend.id(), "Bình");
    USERS.name(stranger.id(), "Lạ");
    USERS.name(moderator.id(), "Duyệt");
    USERS.befriend(author.id(), friend.id());
    return new Cast(author, friend, stranger, moderator);
  }

  private HttpResponse<String> list(Member me, Member of) {
    return call("GET", POSTS + "?authorId=" + of.id(), me.token());
  }

  private HttpResponse<String> tagged(Member me, String tag) {
    return send("POST", "/api/hashtags/posts", me.token(), "{\"tag\":\"" + tag + "\"}");
  }

  private HttpResponse<String> cards(Member me, String post) {
    return call("GET", POSTS + "/cards?ids=" + post, me.token());
  }

  private HttpResponse<String> original(Member viewer, String post) {
    return call(
        "GET",
        "/internal/posts/" + post + "/original?viewerId=" + viewer.id(),
        serviceToken("posts.internal.read"));
  }

  private HttpResponse<String> remove(Member moderator, String post) {
    return call("DELETE", "/api/moderation/posts/" + post, moderator.token());
  }

  /** Không đường đọc nào của người khác thấy bài, không tương tác nào được. */
  private void hiddenFromEveryoneElse(Cast cast, String post, String tag) {
    for (var other : List.of(cast.friend(), cast.stranger(), cast.moderator())) {
      assertThat(viewPost(other, post).statusCode()).isEqualTo(404);
      assertThat(call("GET", POSTS + "/" + post + "/comments", other.token()).statusCode())
          .isEqualTo(404);
      assertThat(call("GET", POSTS + "/" + post + "/reactions", other.token()).statusCode())
          .isEqualTo(404);
      assertThat(
              send("POST", POSTS + "/" + post + "/people", other.token(), "{\"q\":\"\"}")
                  .statusCode())
          .isEqualTo(404);
      assertThat(list(other, cast.author()).body()).doesNotContain(post);
      assertThat(tagged(other, tag).body()).doesNotContain(post);
      assertThat(call("GET", "/api/feed?size=30", other.token()).body()).doesNotContain(post);
      var card = body(cards(other, post)).path("items").get(0);
      assertThat(card.path("available").asBoolean()).isFalse();
      assertThat(react(other, post).statusCode()).isEqualTo(404);
      assertThat(comment(other, post).statusCode()).isEqualTo(404);
      assertThat(create(other, sharing(post)).statusCode()).isEqualTo(404);
      assertThat(original(other, post).statusCode()).isEqualTo(404);
      assertThat(edit(other, post, change(1, "bị sửa", "PUBLIC")).statusCode()).isEqualTo(404);
      assertThat(deletePost(other, post).statusCode()).isEqualTo(404);
      assertThat(retry(other, post).statusCode()).isEqualTo(404);
      assertThat(discard(other, post).statusCode()).isEqualTo(404);
      assertThat(narrow(other, post, "ONLY_ME").statusCode()).isEqualTo(404);
    }
    assertThat(remove(cast.moderator(), post).statusCode()).isEqualTo(404);
    assertThat(original(cast.author(), post).statusCode()).isEqualTo(404);
  }

  /** Người đăng đọc được, mọi tương tác bị từ chối và không đổi gì. */
  private void authorMayOnlyRead(Cast cast, String post) {
    var me = cast.author();
    assertThat(viewPost(me, post).statusCode()).isEqualTo(200);
    assertThat(list(me, me).body()).contains(post);
    for (var response :
        List.of(
            edit(me, post, change(1, "bị sửa", "PUBLIC")),
            react(me, post),
            call("DELETE", POSTS + "/" + post + "/reaction", me.token()),
            comment(me, post),
            create(me, sharing(post)),
            send("PUT", POSTS + "/" + post + "/commenting", me.token(), "{\"open\":false}"),
            narrow(me, post, "ONLY_ME"))) {
      assertThat(response.statusCode()).as(response.body()).isEqualTo(409);
      assertThat(code(response)).isEqualTo("POST_PUBLISHING");
    }
  }

  private static Map<String, Object> sharing(String post) {
    var body = body("chia sẻ", "PUBLIC");
    body.put("sharedPostId", post);
    return body;
  }

  @Test
  void aNewPostIsOnlyItsAuthorsUntilTheIndexHasIt() {
    var cast = cast();
    var tag = "t" + UUID.randomUUID().toString().substring(0, 8);
    var request = body("chào @[1] #" + tag, "PUBLIC");
    request.put("mentions", List.of(Map.of("number", 1, "userId", cast.friend().id())));
    request.put("attachmentIds", pictures(cast.author(), 1));

    var response = create(cast.author(), request);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var post = body(response).path("id").asString();
    assertThat(body(response).path("publishing").path("state").asString()).isEqualTo("PUBLISHING");
    assertThat(body(response).path("publishing").path("draft").isNull()).isTrue();
    var command = command(post, 1);
    var left = Duration.between(CLOCK.instant(), java.time.Instant.parse(command.path("deadline").asString()));
    assertThat(left).isBetween(Duration.ofSeconds(10), Duration.ofSeconds(20));
    hiddenFromEveryoneElse(cast, post, tag);
    authorMayOnlyRead(cast, post);
    assertThat(column(post, "comment_count")).isZero();
    assertThat(events("post.mentioned", post)).isEmpty();
    // Gửi lại cùng mã: bài đã lưu, ở trạng thái đang có.
    var again = create(cast.author(), request);
    assertThat(again.statusCode()).isEqualTo(200);
    assertThat(body(again).path("publishing").path("state").asString()).isEqualTo("PUBLISHING");

    completed(post, 1);
    awaitState(post, null);

    assertThat(seen(cast.friend(), post).path("publishing").isNull()).isTrue();
    assertThat(seen(cast.author(), post).path("publishing").isNull()).isTrue();
    assertThat(list(cast.stranger(), cast.author()).body()).contains(post);
    assertThat(tagged(cast.stranger(), tag).body()).contains(post);
    completed(post, 1);
    rejected(post, 1);
    var mentioned = events("post.mentioned", post);
    assertThat(mentioned).hasSize(1);
    assertThat(mentioned.getFirst().path("payload").path("recipientIds").get(0).asString())
        .isEqualTo(cast.friend().id().toString());
    assertThat(events("signal.post.changed", post)).hasSize(1);
    assertThat(events("post.index.changed", post)).isNotEmpty();
    assertThat(seen(cast.friend(), post).path("id").asString()).isEqualTo(post);
  }

  @Test
  void theShareCountGrowsOnlyWhenTheShareAppears() {
    var cast = cast();
    var original = live(cast.friend(), "gốc", "PUBLIC");

    var response = create(cast.author(), sharing(original));
    var share = body(response).path("id").asString();

    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(column(original, "share_count")).isZero();
    index(share);
    assertThat(column(original, "share_count")).isEqualTo(1);
    var changed = events("post.index.changed", original);
    assertThat(changed).isNotEmpty();
    assertThat(seen(cast.stranger(), share).path("sharedPost").path("available").asBoolean())
        .isTrue();
    assertThat(deletePost(cast.author(), share).statusCode()).isEqualTo(204);
    assertThat(column(original, "share_count")).isZero();
  }

  @Test
  void aShareThatNeverAppearedNeverLowersTheShareCount() {
    var cast = cast();
    var original = live(cast.friend(), "gốc", "PUBLIC");
    index(body(create(cast.stranger(), sharing(original))).path("id").asString());
    var deleted = body(create(cast.author(), sharing(original))).path("id").asString();
    var discarded = body(create(cast.author(), sharing(original))).path("id").asString();
    var old = body(create(cast.author(), sharing(original))).path("id").asString();
    reject(discarded);
    reject(old);

    assertThat(deletePost(cast.author(), deleted).statusCode()).isEqualTo(204);
    assertThat(discard(cast.author(), discarded).statusCode()).isEqualTo(204);
    CLOCK.advance(Duration.ofDays(8));
    cleanUpPosts();

    assertThat(postRow(old)).isNull();
    assertThat(column(original, "share_count")).isEqualTo(1);
  }

  @Test
  void aShareWhoseOriginalIsGoneStillAppears() {
    var cast = cast();
    var original = live(cast.friend(), "gốc", "PUBLIC");
    var share = body(create(cast.author(), sharing(original))).path("id").asString();
    assertThat(deletePost(cast.friend(), original).statusCode()).isEqualTo(204);

    index(share);

    assertThat(seen(cast.stranger(), share).path("sharedPost").path("available").asBoolean())
        .isFalse();
  }

  @Test
  void arejectedPostIsCancelledAndKeptForItsAuthorOnly() {
    var cast = cast();
    var tag = "t" + UUID.randomUUID().toString().substring(0, 8);
    var request = body("hỏng @[1] #" + tag, "FRIENDS");
    request.put("mentions", List.of(Map.of("number", 1, "userId", cast.friend().id())));
    request.put("attachmentIds", pictures(cast.author(), 2));
    var post = body(create(cast.author(), request)).path("id").asString();
    assertThat(sends(cast.author())).isEqualTo(1);

    reject(post);

    var mine = seen(cast.author(), post);
    assertThat(mine.path("publishing").path("state").asString()).isEqualTo("CANCELLED");
    assertThat(mine.path("publishing").path("draft").isNull()).isTrue();
    assertThat(mine.path("text").asString()).isEqualTo("hỏng @[1] #" + tag);
    assertThat(mine.path("visibility").asString()).isEqualTo("FRIENDS");
    assertThat(mine.path("attachments")).hasSize(2);
    assertThat(sends(cast.author())).isZero();
    assertThat(column(post, "index_version")).isEqualTo(2);
    hiddenFromEveryoneElse(cast, post, tag);
    authorMayOnlyRead(cast, post);
    completed(post, 1);
    pause(500);
    assertThat(state(post)).isEqualTo("NEW/FAILED");
    assertThat(viewPost(cast.friend(), post).statusCode()).isEqualTo(404);
    assertThat(events("post.mentioned", post)).isEmpty();
    assertThat(events("signal.post.changed", post)).isNotEmpty();
    assertThat(events("post.index.changed", post).getLast().path("payload").path("version").asInt())
        .isEqualTo(2);
  }

  @Test
  void aPostWithoutAnAnswerIsCancelledAfterTwentySeconds() {
    var me = author();
    var post = created(me, "không ai trả lời", "PUBLIC");

    expire(post);

    assertThat(seen(me, post).path("publishing").path("state").asString()).isEqualTo("CANCELLED");
    assertThat(sends(me)).isZero();
    completed(post, 1);
    pause(500);
    assertThat(viewPost(member(), post).statusCode()).isEqualTo(404);
  }

  @Test
  void retryingGivesANewTimeAndTurnAndGivesOnePost() {
    var cast = cast();
    var me = cast.author();
    var tag = "t" + UUID.randomUUID().toString().substring(0, 8);
    var request = body("lại @[1] #" + tag, "PUBLIC");
    request.put("mentions", List.of(Map.of("number", 1, "userId", cast.friend().id())));
    var post = body(create(me, request)).path("id").asString();
    reject(post);
    var first = time("posts", "id", post);
    CLOCK.advance(Duration.ofMinutes(5));

    var response = retry(me, post);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(body(response).path("publishing").path("state").asString()).isEqualTo("PUBLISHING");
    assertThat(retry(me, post).statusCode()).isEqualTo(200);

    var second = time("posts", "id", post);
    assertThat(second).isAfter(first);
    assertThat(time("post_hashtags", "post_id", post)).isEqualTo(second);
    assertThat(sends(me)).isEqualTo(1);
    assertThat(versionWaiting(post)).isEqualTo(3);
    command(post, 3);
    completed(post, 1);
    pause(500);
    assertThat(state(post)).isEqualTo("NEW/WAITING");
    completed(post, 3);
    awaitState(post, null);
    assertThat(seen(cast.stranger(), post).path("id").asString()).isEqualTo(post);
    var page = body(tagged(cast.stranger(), tag)).path("items");
    assertThat(page).hasSize(1);
    assertThat(events("post.mentioned", post)).hasSize(1);
    var done = retry(me, post);
    assertThat(done.statusCode()).isEqualTo(409);
    assertThat(code(done)).isEqualTo("NOTHING_TO_RETRY");
    assertThat(retry(cast.friend(), post).statusCode()).isEqualTo(404);
  }

  @Test
  void retryingTakesOneOfTheFiftyTurns() {
    var me = author();
    var post = created(me, "hết lượt", "PUBLIC");
    reject(post);
    jdbc.update(
        "insert into post_sends (author_id, sent_at)"
            + " select ?, ?::timestamptz from generate_series(1, 50)",
        me.id(),
        CLOCK.instant().toString());

    var response = retry(me, post);

    assertThat(response.statusCode()).isEqualTo(429);
    assertThat(code(response)).isEqualTo("POST_LIMIT");
    assertThat(body(response).path("retryAt").asString()).isNotEmpty();
    assertThat(state(post)).isEqualTo("NEW/FAILED");
  }

  @Test
  void discardingDeletingAndSevenDaysRemoveEverything() {
    var me = author();
    var request = body("bỏ #bodi", "PUBLIC");
    request.put("attachmentIds", pictures(me, 1));
    var discarded = body(create(me, request)).path("id").asString();
    var asset = processed(body(viewPost(me, discarded)).path("attachments").get(0).path("id").asString());
    var waiting = created(me, "đang chờ", "PUBLIC");
    var six = created(me, "sáu ngày", "PUBLIC");
    var eight = created(me, "tám ngày", "PUBLIC");

    var busy = discard(me, waiting);
    assertThat(busy.statusCode()).isEqualTo(409);
    assertThat(code(busy)).isEqualTo("POST_PUBLISHING");
    assertThat(deletePost(me, waiting).statusCode()).isEqualTo(204);
    completed(waiting, 1);

    reject(discarded);
    assertThat(discard(me, discarded).statusCode()).isEqualTo(204);
    assertThat(postRow(discarded)).isNull();
    assertThat(filesOf(discarded)).isZero();
    awaitOutbox();
    assertThat(deletions(asset)).isEqualTo(1);

    reject(six);
    reject(eight);
    jdbc.update(
        "update post_publishings set failed_at = ? where post_id = ?::uuid",
        java.sql.Timestamp.from(CLOCK.instant().minus(Duration.ofDays(6))),
        six);
    jdbc.update(
        "update post_publishings set failed_at = ? where post_id = ?::uuid",
        java.sql.Timestamp.from(CLOCK.instant().minus(Duration.ofDays(8))),
        eight);
    cleanUpPosts();

    assertThat(postRow(six)).isNotNull();
    assertThat(postRow(eight)).isNull();
    assertThat(state(eight)).isNull();
    assertThat(postRow(waiting)).isNull();
  }

  @Test
  void retryingDaysLaterTellsOnlyThoseStillAllowed() {
    var me = author();
    var people = mentionedFriends(me);
    var request = body("@[1] @[2] @[3]", "FRIENDS");
    request.put("mentions", people.marks());
    var post = body(create(me, request)).path("id").asString();
    reject(post);
    fallOut(me, people);

    assertThat(retry(me, post).statusCode()).isEqualTo(200);
    index(post);

    assertThat(told(post)).containsExactly(people.stays().id().toString());
  }
}
