package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-007, TC-008: sửa bài, bản cũ còn nguyên với người khác tới khi bản mới vào chỉ mục. */
class PostEditingIntegrationTest extends PublishingTestSupport {

  private record Old(Member author, Member friend, Member stranger, String post, List<String> files) {}

  /** Bài Công khai có hai ảnh đã xử lý xong, một cảm xúc và một thẻ. */
  private Old old() {
    var author = author();
    var friend = member();
    var stranger = member();
    USERS.name(friend.id(), "Bình");
    USERS.name(stranger.id(), "Lạ");
    USERS.befriend(author.id(), friend.id());
    var files = pictures(author, 2);
    var request = body("chữ cũ #cu", "PUBLIC");
    request.put("attachmentIds", files);
    var post = body(create(author, request)).path("id").asString();
    files.forEach(this::processed);
    index(post);
    return new Old(author, friend, stranger, post, files);
  }

  /** Như người khác thấy, trừ link ký (đổi theo giờ). */
  private String shown(Member me, String post) {
    var seen = (tools.jackson.databind.node.ObjectNode) seen(me, post);
    seen.path("attachments")
        .forEach(
            it ->
                ((tools.jackson.databind.node.ObjectNode) it)
                    .remove(List.of("small", "medium", "large")));
    return seen.toString();
  }

  private static Map<String, Object> withFiles(Map<String, Object> change, List<String> files) {
    change.put("attachmentIds", files);
    return change;
  }

  private String fileStatus(String id) {
    var row = fileRow(id);
    return row == null ? null : (row.get("draft") + " " + row.get("status"));
  }

  @Test
  void everyoneElseReadsTheOldPostUntilTheNewOneIsIndexed() {
    var old = old();
    var me = old.author();
    var post = old.post();
    var before = shown(old.stranger(), post);
    var added = onePicture(me);
    var change =
        withFiles(change(1, "chữ mới @[1] #moi", "PUBLIC"), List.of(old.files().get(1), added));
    change.put("mentions", List.of(Map.of("number", 1, "userId", old.friend().id())));

    var saved = edited(me, post, change);

    assertThat(saved.path("text").asString()).isEqualTo("chữ cũ #cu");
    assertThat(saved.path("publishing").path("state").asString()).isEqualTo("SAVING");
    var draft = saved.path("publishing").path("draft");
    assertThat(draft.path("text").asString()).isEqualTo("chữ mới @[1] #moi");
    assertThat(draft.path("visibility").asString()).isEqualTo("PUBLIC");
    assertThat(attachmentIds(draft)).containsExactly(old.files().get(1), added);
    assertThat(draft.path("attachments").get(1).path("status").asString()).isEqualTo("PROCESSING");
    assertThat(draft.path("mentions").get(0).path("person").path("displayName").asString())
        .isEqualTo("Bình");
    var asset = processed(added);
    assertThat(shown(old.stranger(), post)).isEqualTo(before);
    assertThat(events("post.mentioned", post)).isEmpty();
    var again = edit(me, post, change(1, "chữ khác", "PUBLIC"));
    assertThat(again.statusCode()).isEqualTo(409);
    assertThat(code(again)).isEqualTo("POST_PUBLISHING");
    var busy = discard(me, post);
    assertThat(busy.statusCode()).isEqualTo(409);
    assertThat(code(busy)).isEqualTo("POST_PUBLISHING");
    assertThat(react(old.stranger(), post).statusCode()).isEqualTo(200);
    assertThat(comment(old.friend(), post).statusCode()).isEqualTo(201);
    var removedAsset = (UUID) fileRow(old.files().getFirst()).get("asset_id");
    assertThat(deletions(removedAsset)).isZero();
    command(post, versionWaiting(post));

    index(post);

    var now = seen(old.stranger(), post);
    assertThat(now.path("text").asString()).isEqualTo("chữ mới @[1] #moi");
    assertThat(now.path("version").asInt()).isEqualTo(2);
    assertThat(now.path("editedAt").isNull()).isFalse();
    assertThat(attachmentIds(now)).containsExactly(old.files().get(1), added);
    assertThat(now.path("attachments").get(1).path("large").asString()).contains(asset.toString());
    assertThat(now.path("reactions").path("total").asInt()).isEqualTo(1);
    assertThat(now.path("commentCount").asInt()).isEqualTo(1);
    assertThat(now.path("publishing").isNull()).isTrue();
    assertThat(fileRow(old.files().getFirst())).isNull();
    assertThat(fileStatus(added)).isEqualTo("false READY");
    awaitOutbox();
    assertThat(deletions(removedAsset)).isEqualTo(1);
    assertThat(events("post.mentioned", post)).hasSize(1);
    assertThat(
            jdbc.queryForList(
                "select tag from post_hashtags where post_id = ?::uuid", String.class, post))
        .containsExactly("moi");
  }

  @Test
  void aFailedEditLeavesThePostAsItWasAndKeepsTheDraft() {
    var old = old();
    var me = old.author();
    var post = old.post();
    var before = shown(old.stranger(), post);
    var added = onePicture(me);
    edited(
        me,
        post,
        withFiles(change(1, "chữ mới", "PUBLIC"), List.of(old.files().get(0), added)));

    expire(post);

    assertThat(shown(old.stranger(), post)).isEqualTo(before);
    var mine = seen(me, post);
    assertThat(mine.path("publishing").path("state").asString()).isEqualTo("SAVE_FAILED");
    assertThat(mine.path("publishing").path("draft").path("text").asString()).isEqualTo("chữ mới");
    assertThat(mine.path("editedAt").isNull()).isTrue();
    assertThat(fileStatus(added)).startsWith("true");
    assertThat(seen(old.stranger(), post).path("publishing").isNull()).isTrue();

    var retried = retry(me, post);
    assertThat(retried.statusCode()).as(retried.body()).isEqualTo(200);
    assertThat(body(retried).path("publishing").path("state").asString()).isEqualTo("SAVING");
    command(post, versionWaiting(post));
    index(post);
    assertThat(seen(old.stranger(), post).path("text").asString()).isEqualTo("chữ mới");
    assertThat(fileRow(old.files().get(1))).isNull();
    assertThat(retry(me, post).statusCode()).isEqualTo(409);
  }

  @Test
  void discardingOrEditingAgainOrSevenDaysDropsTheDraft() {
    var old = old();
    var me = old.author();
    var post = old.post();
    var first = onePicture(me);
    edited(me, post, withFiles(change(1, "nháp một", "PUBLIC"), List.of(first)));
    reject(post);

    assertThat(discard(me, post).statusCode()).isEqualTo(204);
    assertThat(discard(me, post).statusCode()).isEqualTo(204);
    assertThat(state(post)).isNull();
    assertThat(fileRow(first)).isNull();
    assertThat(filesOf(post)).isEqualTo(2);

    var second = onePicture(me);
    var third = onePicture(me);
    edited(me, post, withFiles(change(1, "nháp hai", "PUBLIC"), List.of(second, third)));
    reject(post);
    // Sửa tiếp khi còn Draft hỏng: file của Draft cũ còn dùng được, file không dùng nữa bị xoá.
    edited(
        me,
        post,
        withFiles(change(1, "nháp ba", "PUBLIC"), List.of(third, old.files().get(0))));
    assertThat(fileRow(second)).isNull();
    assertThat(fileRow(old.files().get(1))).isNotNull();
    reject(post);
    CLOCK.advance(Duration.ofDays(6));
    cleanUpPosts();
    assertThat(state(post)).isEqualTo("EDIT/FAILED");
    CLOCK.advance(Duration.ofDays(2));
    cleanUpPosts();

    assertThat(state(post)).isNull();
    assertThat(fileRow(third)).isNull();
    assertThat(filesOf(post)).isEqualTo(2);
    assertThat(seen(old.stranger(), post).path("text").asString()).isEqualTo("chữ cũ #cu");
  }

  @Test
  void narrowingTakesEffectAtOnceAndIsNeverTakenBack() {
    var old = old();
    var me = old.author();
    var post = old.post();

    var saved = edited(me, post, withFiles(change(1, "chữ mới", "FRIENDS"), old.files()));

    assertThat(saved.path("visibility").asString()).isEqualTo("FRIENDS");
    assertThat(saved.path("publishing").path("state").asString()).isEqualTo("SAVING");
    assertThat(viewPost(old.stranger(), post).statusCode()).isEqualTo(404);
    assertThat(seen(old.friend(), post).path("text").asString()).isEqualTo("chữ cũ #cu");
    reject(post);
    assertThat(viewPost(old.stranger(), post).statusCode()).isEqualTo(404);
    var mine = seen(me, post);
    assertThat(mine.path("visibility").asString()).isEqualTo("FRIENDS");
    assertThat(mine.path("publishing").path("draft").path("visibility").asString())
        .isEqualTo("FRIENDS");

    assertThat(narrow(me, post, "ONLY_ME").statusCode()).isEqualTo(200);
    assertThat(retry(me, post).statusCode()).isEqualTo(200);
    index(post);

    assertThat(seen(me, post).path("visibility").asString()).isEqualTo("ONLY_ME");
    assertThat(seen(me, post).path("text").asString()).isEqualTo("chữ mới");
    assertThat(viewPost(old.friend(), post).statusCode()).isEqualTo(404);
  }

  @Test
  void narrowingWhileAnEditWaitsAlsoNarrowsTheDraftAndWhoIsTold() {
    var old = old();
    var me = old.author();
    var post = old.post();
    var change = withFiles(change(1, "mới @[1]", "PUBLIC"), old.files());
    change.put("mentions", List.of(Map.of("number", 1, "userId", old.friend().id())));
    edited(me, post, change);
    var version = column(post, "index_version");

    var response = narrow(me, post, "ONLY_ME");

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(body(response).path("publishing").path("draft").path("visibility").asString())
        .isEqualTo("ONLY_ME");
    assertThat(viewPost(old.friend(), post).statusCode()).isEqualTo(404);
    assertThat(column(post, "index_version")).isEqualTo(version + 1);
    index(post);
    assertThat(seen(me, post).path("visibility").asString()).isEqualTo("ONLY_ME");
    assertThat(events("post.mentioned", post)).isEmpty();
  }

  @Test
  void onlyANarrowerVisibilityIsAccepted() {
    var old = old();
    var me = old.author();
    var post = old.post();

    for (var visibility : List.of("PUBLIC", "LẠ")) {
      var response = narrow(me, post, visibility);
      assertThat(response.statusCode()).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
    assertThat(narrow(old.stranger(), post, "ONLY_ME").statusCode()).isEqualTo(403);
    assertThat(narrow(me, post, "FRIENDS").statusCode()).isEqualTo(200);
    assertThat(narrow(old.stranger(), post, "ONLY_ME").statusCode()).isEqualTo(404);
    var widened = edited(me, post, withFiles(change(2, "chữ cũ #cu", "PUBLIC"), old.files()));
    assertThat(widened.path("visibility").asString()).isEqualTo("FRIENDS");
    assertThat(viewPost(old.stranger(), post).statusCode()).isEqualTo(404);
    index(post);
    assertThat(seen(old.stranger(), post).path("editedAt").isNull()).isTrue();
  }

  @Test
  void filesAloneAndNarrowingAloneDoNotWait() {
    var old = old();
    var me = old.author();
    var post = old.post();
    var draftOnly = onePicture(me);
    edited(me, post, withFiles(change(1, "nháp", "PUBLIC"), List.of(draftOnly)));
    reject(post);

    var narrowed = edited(me, post, withFiles(change(1, "chữ cũ #cu", "FRIENDS"), old.files()));

    // Chỉ thu hẹp thì giữ Draft hỏng và file của nó.
    assertThat(narrowed.path("publishing").path("state").asString()).isEqualTo("SAVE_FAILED");
    assertThat(fileRow(draftOnly)).isNotNull();
    assertThat(viewPost(old.stranger(), post).statusCode()).isEqualTo(404);

    var files = new ArrayList<>(List.of(old.files().get(1)));
    var changed = edited(me, post, withFiles(change(2, "chữ cũ #cu", "FRIENDS"), files));

    assertThat(changed.path("publishing").isNull()).isTrue();
    assertThat(attachmentIds(seen(old.friend(), post))).containsExactly(old.files().get(1));
    assertThat(fileRow(draftOnly)).isNull();
    assertThat(state(post)).isNull();
  }

  @Test
  void aBrokenPostStaysHiddenWhileAnEditAddingAPictureWaits() {
    var me = author();
    var file = onePicture(me);
    var request = body("", "PUBLIC");
    request.put("attachmentIds", List.of(file));
    var post = body(create(me, request)).path("id").asString();
    broke(file);
    index(post);
    var other = member();
    assertThat(viewPost(other, post).statusCode()).isEqualTo(404);
    var added = onePicture(me);

    edited(me, post, withFiles(change(1, "có chữ rồi", "PUBLIC"), List.of(added)));
    processed(added);

    assertThat(viewPost(other, post).statusCode()).isEqualTo(404);
    reject(post);
    assertThat(viewPost(other, post).statusCode()).isEqualTo(404);
    assertThat(retry(me, post).statusCode()).isEqualTo(200);
    index(post);
    assertThat(seen(other, post).path("text").asString()).isEqualTo("có chữ rồi");
  }

  @Test
  void deletingAPostWithAWaitingEditIsImmediate() {
    var old = old();
    var me = old.author();
    var post = old.post();
    var added = onePicture(me);
    edited(me, post, withFiles(change(1, "mới", "PUBLIC"), List.of(added)));
    var version = versionWaiting(post);

    assertThat(deletePost(me, post).statusCode()).isEqualTo(204);
    completed(post, version);
    pause(500);

    assertThat(postRow(post)).isNull();
    assertThat(filesOf(post)).isZero();
    assertThat(state(post)).isNull();
    JsonNode last = events("post.index.changed", post).getLast();
    assertThat(last.path("payload").path("version").asLong()).isEqualTo(version + 1);
  }

  @Test
  void retryingAFailedEditTellsOnlyThoseStillAllowed() {
    var me = author();
    var people = mentionedFriends(me);
    var post = live(me, "chưa nhắc ai", "FRIENDS");
    var request = change(1, "@[1] @[2] @[3]", "FRIENDS");
    request.put("mentions", people.marks());
    edited(me, post, request);
    reject(post);
    fallOut(me, people);

    assertThat(retry(me, post).statusCode()).isEqualTo(200);
    index(post);

    assertThat(told(post)).containsExactly(people.stays().id().toString());
  }
}
