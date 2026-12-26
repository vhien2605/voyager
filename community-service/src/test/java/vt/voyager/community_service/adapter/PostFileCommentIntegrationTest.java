package vt.voyager.community_service.adapter;

import java.util.function.Supplier;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Một ảnh trong bình luận: TC-019, TC-014, TC-004, TC-006, TC-007 phần ảnh bình luận. */
class PostFileCommentIntegrationTest extends PostFileTestSupport {

  private HttpResponse<String> send(
      Member me, UUID client, String post, String replyTo, String text, String picture) {
    var body = new LinkedHashMap<String, Object>();
    body.put("clientCommentId", client);
    body.put("replyToId", replyTo);
    body.put("text", text);
    body.put("attachmentId", picture);
    return send(
        "POST", POSTS + "/" + post + "/comments", me.token(), json.writeValueAsString(body));
  }

  private HttpResponse<String> say(Member me, String post, String text, String picture) {
    return send(me, UUID.randomUUID(), post, null, text, picture);
  }

  private String said(Member me, String post, String replyTo, String text, String picture) {
    var response = send(me, UUID.randomUUID(), post, replyTo, text, picture);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return body(response).path("id").asString();
  }

  private HttpResponse<String> change(
      Member me, String comment, long version, String text, String picture) {
    var body = new LinkedHashMap<String, Object>();
    body.put("version", version);
    body.put("text", text);
    body.put("attachmentId", picture);
    return send("PUT", "/api/comments/" + comment, me.token(), json.writeValueAsString(body));
  }

  private JsonNode picture(Member me, String comment) {
    var response = call("GET", "/api/comments/" + comment, me.token());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response).path("comment").path("attachment");
  }

  private long picturesOf(String post) {
    return jdbc.queryForObject(
        "select count(*) from post_attachments where post_id = ?::uuid and comment_id is not null",
        Long.class,
        post);
  }

  private void refused(HttpResponse<String> response, String field) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(body(response).path("field").asString()).isEqualTo(field);
  }

  @Test
  void onlyOneOwnUnusedUploadedPictureIsAccepted() {
    var a = author();
    var b = author();
    var post = published(a, "bài", List.of());
    var used = onePicture(b);
    said(b, post, null, "", used);
    var old = onePicture(b);
    aged(old, Duration.ofMinutes(61));

    for (var bad : List.of(oneVideo(b), onePicture(a), used, old, UUID.randomUUID().toString())) {
      refused(say(b, post, "x", bad), "attachmentId");
    }
    refused(say(b, post, "", null), "text");
    var notThere = postFiles(b, false, picture()).getFirst();
    var missing = say(b, post, "x", notThere);
    assertThat(missing.statusCode()).as(missing.body()).isEqualTo(409);
    assertThat(code(missing)).isEqualTo("UPLOAD_MISSING");
    assertThat(body(missing).path("attachmentIds").get(0).asString()).isEqualTo(notThere);
    assertThat(picturesOf(post)).isEqualTo(1);

    var client = UUID.randomUUID();
    var mine = onePicture(b);
    var first = send(b, client, post, null, "", mine);
    var again = send(b, client, post, null, "", mine);
    assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
    assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
    assertThat(body(again).path("attachment").path("id").asString()).isEqualTo(mine);
    assertThat(picturesOf(post)).isEqualTo(2);
  }

  @Test
  void theCommentShowsAtOnceAndAFailedPictureOnlyToItsWriter() {
    var a = author();
    var b = author();
    var post = published(a, "bài", List.of());
    var file = onePicture(b);
    var broken = onePicture(b);

    var response = say(b, post, "xem", file);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    assertThat(body(response).path("attachment").path("status").asString())
        .isEqualTo("PROCESSING");
    var comment = body(response).path("id").asString();
    var other = said(b, post, null, "", broken);
    var asset = processed(file);
    broke(broken);
    var ready = picture(a, comment);
    assertThat(ready.path("small").asString()).contains("/" + asset + "/480.jpg?e=");
    assertThat(ready.path("medium").asString()).contains("/" + asset + "/1080.jpg?e=");
    assertThat(ready.path("large").asString()).contains("/" + asset + "/2048.jpg?e=");
    assertThat(picture(b, other).path("status").asString()).isEqualTo("FAILED");
    assertThat(picture(a, other).isNull()).isTrue();
    var list = call("GET", POSTS + "/" + post + "/comments", a.token());
    assertThat(list.body()).contains(asset.toString()).doesNotContain(broken);
    awaitOutbox();
    // Bỏ tín hiệu lúc bài hiện ra (N28), tín hiệu đó không mang mã bình luận.
    Supplier<List<JsonNode>> ofComments =
        () ->
            signals(post).stream()
                .filter(it -> !it.path("payload").path("commentId").isNull())
                .toList();
    await(() -> ofComments.get().size() == 2);
    for (var signal : ofComments.get()) {
      var payload = signal.path("payload");
      assertThat(payload.path("commentId").asString()).isIn(comment, other);
      assertThat(payload.path("recipientIds").size()).isEqualTo(1);
      assertThat(payload.path("recipientIds").get(0).asString()).isEqualTo(b.id().toString());
    }
    // Ảnh của bình luận không lẫn vào file của bài.
    assertThat(body(viewPost(a, post)).path("attachments").size()).isZero();
  }

  @Test
  void aPutIsTheFinalStateOfThePicture() {
    var a = author();
    var post = published(a, "bài", List.of());
    var first = onePicture(a);
    var comment = said(a, post, null, "chữ", first);
    var firstAsset = processed(first);

    var kept = change(a, comment, 1, "chữ", first);
    assertThat(kept.statusCode()).as(kept.body()).isEqualTo(200);
    assertThat(body(kept).path("editedAt").isNull()).isTrue();

    var second = onePicture(a);
    var stale = change(a, comment, 1, "chữ", second);
    assertThat(stale.statusCode()).as(stale.body()).isEqualTo(409);
    var replaced = change(a, comment, 2, "", second);
    assertThat(replaced.statusCode()).as(replaced.body()).isEqualTo(200);
    assertThat(body(replaced).path("attachment").path("id").asString()).isEqualTo(second);
    assertThat(body(replaced).path("editedAt").isNull()).isFalse();
    assertThat(fileRow(first)).isNull();
    awaitOutbox();
    assertThat(deletions(firstAsset)).isEqualTo(1);

    refused(change(a, comment, 3, "", null), "text");
    assertThat(fileRow(second)).isNotNull();
    var removed = change(a, comment, 3, "còn chữ", null);
    assertThat(removed.statusCode()).as(removed.body()).isEqualTo(200);
    assertThat(body(removed).path("attachment").isNull()).isTrue();
    assertThat(picturesOf(post)).isZero();
  }

  @Test
  void deletingACommentABranchOrThePostRemovesEveryPictureOnce() {
    var a = author();
    var post = published(a, "bài", List.of());
    var files = pictures(a, 4);
    var root = said(a, post, null, "gốc", files.get(0));
    said(a, post, root, "trả lời", files.get(1));
    var alone = said(a, post, null, "lẻ", files.get(2));
    said(a, post, null, "còn lại", files.get(3));
    var assets = files.stream().map(this::processed).toList();
    jdbc.update(
        "insert into reactions (target_id, user_id, post_id, kind, created_at)"
            + " values (?::uuid, ?, ?::uuid, 'LIKE', now())",
        root,
        a.id(),
        post);

    assertThat(call("DELETE", "/api/comments/" + alone, a.token()).statusCode()).isEqualTo(204);
    assertThat(picturesOf(post)).isEqualTo(3);
    assertThat(call("DELETE", "/api/comments/" + root, a.token()).statusCode()).isEqualTo(204);
    assertThat(picturesOf(post)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from reactions where target_id = ?::uuid", Long.class, root))
        .isZero();
    assertThat(deletePost(a, post).statusCode()).isEqualTo(204);
    assertThat(filesOf(post)).isZero();
    awaitOutbox();

    for (var asset : assets) {
      assertThat(deletions(asset)).isEqualTo(1);
    }
  }

  @Test
  void someoneWhoMayNotSeeThePostLearnsNothingAboutThePicture() {
    var a = author();
    var stranger = author();
    var post =
        body(publishFiles(a, UUID.randomUUID(), "riêng", "FRIENDS", List.of()))
            .path("id")
            .asString();
    var file = onePicture(a);
    var comment = said(a, post, null, "", file);
    var asset = processed(file);

    for (var address :
        List.of("/api/comments/" + comment, POSTS + "/" + post + "/comments")) {
      var answer = call("GET", address, stranger.token());
      assertThat(answer.statusCode()).as(answer.body()).isEqualTo(404);
      assertThat(answer.body()).doesNotContain(asset.toString(), file);
    }
  }

  /** TC-014: sửa đúng lúc kết quả tới. */
  @Test
  void removingThePictureWhileItsResultArrivesLeavesNoOrphanAsset() throws Exception {
    long deadlocks = deadlocks();
    for (int round = 0; round < 50; round++) {
      var a = author();
      var post = published(a, "bài", List.of());
      var file = onePicture(a);
      var comment = said(a, post, null, "chữ", file);
      var event = UUID.randomUUID();
      var asset = UUID.randomUUID();
      int lag = round % 10;

      var answers =
          together(
              List.<Callable<Integer>>of(
                  () -> {
                    pause(lag);
                    return change(a, comment, 1, "bỏ ảnh", null).statusCode();
                  },
                  () -> {
                    ready(event, file, asset);
                    return 0;
                  }));
      awaitHandled(event);
      awaitOutbox();

      assertThat(answers.get(0)).as("vòng " + round).isEqualTo(200);
      assertThat(fileRow(file)).isNull();
      await(() -> deletions(asset) == 1);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }
}
