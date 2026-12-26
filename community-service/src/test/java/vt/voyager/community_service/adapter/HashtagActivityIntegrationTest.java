package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-011: số người của từng hashtag, gợi ý và hộp thịnh hành. */
class HashtagActivityIntegrationTest extends SearchTestSupport {
  private static final Duration NOW = Duration.ZERO;

  private HttpResponse<String> activity(String after, int size) {
    var body = new LinkedHashMap<String, Object>();
    body.put("after", after);
    body.put("size", size);
    return send(
        "POST",
        "/internal/hashtags/activity",
        serviceToken("posts.index.read"),
        json.writeValueAsString(body));
  }

  /** Các thẻ bắt đầu bằng {@code prefix}, đọc từng trang hai thẻ. */
  private Map<String, JsonNode> activityOf(String prefix) {
    var found = new LinkedHashMap<String, JsonNode>();
    String after = prefix;
    while (after != null && after.startsWith(prefix)) {
      var response = activity(after, 2);
      assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
      var items = body(response).path("items");
      assertThat(items.size()).isLessThanOrEqualTo(2);
      for (var item : items) {
        if (item.path("tag").asString().startsWith(prefix)) {
          assertThat(found.put(item.path("tag").asString(), item)).isNull();
        }
      }
      var next = body(response).path("next");
      after = next.isNull() ? null : next.asString();
    }
    return found;
  }

  @Test
  void everyPersonOnceWithinSevenDaysOnLivePublicPosts() {
    var mark = unique();
    var tag = "#" + mark + "a";
    var author = named("An");
    var commenter = named("Bình luận");
    var reactor = named("Cảm xúc");
    var sharer = named("Chia sẻ");
    var onComment = named("Chỉ thả ở bình luận");
    var old = named("Cũ");
    var locked = named("Khoá");
    var post = written(author, tag);
    for (int i = 0; i < 19; i++) {
      written(author, tag, "PUBLIC", Duration.ofDays(1));
    }
    var comment = commented(post, commenter, Duration.ofDays(4));
    commented(post, commenter, Duration.ofDays(2));
    reacted(post, comment, onComment, NOW);
    reacted(post, reactor, Duration.ofDays(6));
    reacted(post, old, Duration.ofDays(8));
    reacted(post, locked, NOW);
    USERS.lock(locked.id());
    var shared = sharedBy(post, sharer, Duration.ofDays(2));
    var unshared = sharedBy(post, named("Chia sẻ rồi xoá"), NOW);
    jdbc.update("delete from posts where id = ?", unshared);
    unpublished(sharedBy(post, named("Chia sẻ đang chờ"), NOW));
    forgetLocked();

    var found = activityOf(mark);

    assertThat(found).containsOnlyKeys(mark + "a");
    var item = found.get(mark + "a");
    // An (vừa đăng), người bình luận và người chia sẻ (2 ngày), người thả cảm xúc (6 ngày).
    assertThat(item.path("people").asInt()).isEqualTo(4);
    assertThat(item.path("score").asDouble()).isCloseTo(1 + 0.5 + 0.5 + 0.125, within(0.01));
    assertThat(shared).isNotNull();
  }

  @Test
  void onlyTagsOfALivePublicPostInByteOrderAndQuietOnesWithNoPeople() {
    var mark = unique();
    var author = named("An");
    written(author, "#" + mark + "b");
    written(author, "#" + mark + "_", "PUBLIC", Duration.ofDays(30));
    written(author, "#" + mark + "a1");
    written(author, "#" + mark + "friends", "FRIENDS", NOW);
    written(author, "#" + mark + "mine", "ONLY_ME", NOW);
    unpublished(written(author, "#" + mark + "waiting"));
    var broken = written(author, "#" + mark + "broken");
    jdbc.update("update posts set broken = true where id = ?", broken);
    var locked = named("Khoá");
    written(locked, "#" + mark + "locked");
    USERS.lock(locked.id());
    forgetLocked();

    var found = activityOf(mark);

    assertThat(new ArrayList<>(found.keySet()))
        .containsExactly(mark + "_", mark + "a1", mark + "b");
    assertThat(found.get(mark + "_").path("people").asInt()).isZero();
    assertThat(found.get(mark + "_").path("score").asDouble()).isZero();
  }

  @Test
  void aPageOutsideTheLimitsIs400() {
    for (var size : new int[] {0, 1001}) {
      var response = activity(null, size);
      assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
    assertThat(activity(null, 1000).statusCode()).isEqualTo(200);
  }

  private HttpResponse<String> suggest(Member me, String q, Integer limit) {
    var body = new LinkedHashMap<String, Object>();
    body.put("q", q);
    body.put("limit", limit);
    return send("POST", "/api/search/hashtags", me.token(), json.writeValueAsString(body));
  }

  private List<String> tags(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response)
        .path("items")
        .valueStream()
        .map(it -> it.path("tag").asString() + " " + it.path("people").asInt())
        .toList();
  }

  private void offer(List<FakeRecommendService.Tag> list, String tag, int people) {
    list.add(new FakeRecommendService.Tag(tag, people));
  }

  @Test
  void suggestionsAndTrendingDropTagsWithoutALivePublicPostAndStayFull() {
    var mark = unique();
    var author = named("An");
    var me = named("Tôi");
    var locked = named("Khoá");
    var expected = new ArrayList<String>();
    // Chỉ mục còn giữ thẻ của bài vừa thành Bạn bè, của tài khoản vừa bị khoá và của bài đã xoá.
    written(author, "#" + mark + "friends", "FRIENDS", NOW);
    written(locked, "#" + mark + "locked");
    USERS.lock(locked.id());
    for (var tag : List.of("friends", "locked", "gone")) {
      offer(RECOMMEND.trending, mark + tag, 9);
      offer(RECOMMEND.hashtags, mark + tag, 9);
    }
    for (int i = 1; i <= 6; i++) {
      written(author, "#" + mark + i);
      offer(RECOMMEND.trending, mark + i, 9);
      offer(RECOMMEND.hashtags, mark + i, 9);
      expected.add(mark + i + " 9");
    }
    forgetLocked();

    assertThat(tags(call("GET", "/api/hashtags/trending", me.token())))
        .containsExactlyElementsOf(expected.subList(0, 5));
    var sent = RECOMMEND.calls.getLast().body();
    assertThat(sent.path("minPeople").asInt()).isEqualTo(3);
    assertThat(tags(suggest(me, "#" + mark.toUpperCase(), 3)))
        .containsExactlyElementsOf(expected.subList(0, 3));
    assertThat(RECOMMEND.calls.getLast().body().path("prefix").asString()).isEqualTo(mark);
    assertThat(tags(suggest(me, mark, 50))).containsExactlyElementsOf(expected);
  }

  @Test
  void textThatNoTagCanStartWithFindsNothingAndBadInputIs400() {
    var me = named("Tôi");
    for (var q : List.of("da lat", "#", "a-b", "a".repeat(51))) {
      assertThat(tags(suggest(me, q, 3))).as(q).isEmpty();
    }
    assertThat(RECOMMEND.calls).isEmpty();
    for (var response :
        List.of(
            suggest(me, null, 3),
            suggest(me, "  ", 3),
            suggest(me, "a".repeat(101), 3),
            suggest(me, "da", null),
            suggest(me, "da", 0),
            suggest(me, "da", 51))) {
      assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
  }

  @Test
  void recommendServiceDownIs503() {
    var me = named("Tôi");
    RECOMMEND.status = 503;

    for (var response :
        List.of(suggest(me, "da", 3), call("GET", "/api/hashtags/trending", me.token()))) {
      assertThat(response.statusCode()).as(response.body()).isEqualTo(503);
      assertThat(code(response)).isEqualTo("SEARCH_UNAVAILABLE");
    }
  }
}
