package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** TC-027: trang hashtag. */
@ExtendWith(OutputCaptureExtension.class)
class HashtagIntegrationTest extends TagTestSupport {

  /** Thẻ riêng cho mỗi test, để không phụ thuộc bài của test khác. */
  private static String fresh() {
    return "t" + UUID.randomUUID().toString().replace("-", "");
  }

  private UUID written(Member me, String text, String visibility) {
    var response = publish(me, draft(UUID.randomUUID(), text, visibility));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return id(response);
  }

  private void assertInvalid(HttpResponse<String> response, String field) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    assertThat(body(response).path("field").asString()).isEqualTo(field);
  }

  @Test
  void threeSpellingsAreOneTagAndAPrivatePostOfSomeoneElseIsNotThere() {
    var a = named("An");
    var b = named("Bình");
    var tail = fresh();
    var first = written(a, "#ĐàNẵng" + tail, "PUBLIC");
    var second = written(b, "đi #danang" + tail + "!", "PUBLIC");
    written(b, "#DaNang" + tail, "ONLY_ME");

    for (var spelling : new String[] {"ĐàNẵng", "danang", "DaNang"}) {
      var page = tagged(a, spelling + tail);

      assertThat(page.statusCode()).as(page.body()).isEqualTo(200);
      assertThat(ids(page)).containsExactly(second, first);
      assertThat(body(page).path("nextCursor").isNull()).isTrue();
      assertThat(body(page).path("items").get(1).path("text").asString())
          .isEqualTo("#ĐàNẵng" + tail);
    }
  }

  @Test
  void editingReplacesTheTagsAndDeletingRemovesThem() {
    var a = named("An");
    var old = fresh();
    var kept = fresh();
    var post = written(a, "#" + old + " #" + kept + " #" + kept, "PUBLIC");
    assertThat(tagRows(post)).containsExactlyInAnyOrder(old, kept);
    var added = fresh();

    var edited = edit(a, post, change(1, "#" + kept + " #" + added, "PUBLIC"));

    assertThat(edited.statusCode()).isEqualTo(200);
    assertThat(tagRows(post)).containsExactlyInAnyOrder(kept, added);
    assertThat(ids(tagged(a, old))).isEmpty();
    assertThat(ids(tagged(a, added))).containsExactly(post);

    assertThat(delete(a, post).statusCode()).isEqualTo(204);
    assertThat(tagRows(post)).isEmpty();
  }

  @Test
  void moreThanThirtyDifferentTagsSaveNothing() {
    var a = named("An");
    var thirty =
        IntStream.range(0, 30).mapToObj(i -> "#the" + i).collect(Collectors.joining(" "));
    var post = written(a, thirty, "ONLY_ME");
    assertThat(tagRows(post)).hasSize(30);

    var created = publish(a, draft(UUID.randomUUID(), thirty + " #bimat", "PUBLIC"));
    var edited = edit(a, post, change(1, thirty + " #bimat", "ONLY_ME"));

    assertInvalid(created, "text");
    assertInvalid(edited, "text");
    assertThat(created.body() + edited.body()).doesNotContain("bimat");
    assertThat(postsOf(a)).isEqualTo(1);
    assertThat(tagRows(post)).hasSize(30);
  }

  @Test
  void aTagNobodyUsesAndATagWhosePostsAreAllHiddenAnswerTheSame() {
    var a = named("An");
    var viewer = named("Lạ");
    var blocker = named("Đi chặn");
    var locked = named("Bị khoá");
    var tag = fresh();
    written(a, "#" + tag, "ONLY_ME");
    written(a, "#" + tag, "FRIENDS");
    written(blocker, "#" + tag, "PUBLIC");
    USERS.block(blocker.id(), viewer.id());
    written(locked, "#" + tag, "PUBLIC");
    USERS.lock(locked.id());
    // Tên đang nhớ 55 giây: bỏ đi để việc khoá có hiệu lực ngay trong test.
    redis.delete("community:user-summary:" + locked.id());

    var hidden = tagged(viewer, tag);

    assertThat(hidden.statusCode()).isEqualTo(200);
    assertThat(hidden.body()).isEqualTo(tagged(viewer, fresh()).body());
    assertThat(body(hidden).path("items").size()).isZero();
    assertThat(body(hidden).path("nextCursor").isNull()).isTrue();
  }

  @Test
  void thePagesGoNewestFirstWithoutLosingOrRepeatingAPost() {
    var a = named("An");
    var tag = fresh();
    var posts = IntStream.range(0, 5).mapToObj(i -> written(a, i + " #" + tag, "PUBLIC")).toList();

    var seen = new java.util.ArrayList<UUID>();
    String cursor = null;
    for (int page = 0; page < 3; page++) {
      var request = new LinkedHashMap<String, Object>();
      request.put("tag", tag);
      request.put("size", 2);
      request.put("cursor", cursor);
      var response = tagged(a, request);
      seen.addAll(ids(response));
      cursor = body(response).path("nextCursor").asString(null);
    }

    assertThat(cursor).isNull();
    assertThat(seen).containsExactlyElementsOf(posts.reversed());
  }

  @Test
  void brokenRequestsAre400AndTheTagNeverReachesTheLog(CapturedOutput output) {
    var a = named("An");
    var tag = fresh();
    written(a, "#" + tag, "PUBLIC");

    for (var broken : new String[] {"a", "2026", "#" + tag, tag + " x", "a".repeat(51)}) {
      var response = tagged(a, broken);
      assertInvalid(response, "tag");
      assertThat(response.body()).doesNotContain(tag);
    }
    assertInvalid(tagged(a, Map.of()), "tag");
    assertInvalid(tagged(a, Map.of("tag", tag, "size", 21)), "size");
    assertInvalid(tagged(a, Map.of("tag", tag, "cursor", "xx")), "cursor");
    assertThat(ids(tagged(a, tag))).hasSize(1);
    assertThat(
            send("POST", "/api/hashtags/posts", null, "{\"tag\":\"" + tag + "\"}").statusCode())
        .isEqualTo(401);
    assertThat(output.getAll()).doesNotContain(tag);
  }
}
