package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-003: chỉ mục giả trả mọi bài, community-service lọc theo quyền và theo chữ đang hiện. */
class PostSearchIntegrationTest extends SearchTestSupport {

  private HttpResponse<String> search(Member me, String q, String cursor, Integer size) {
    var body = new LinkedHashMap<String, Object>();
    body.put("q", q);
    body.put("cursor", cursor);
    body.put("size", size);
    return send("POST", "/api/search/posts", me.token(), json.writeValueAsString(body));
  }

  private UUID indexed(UUID post) {
    var at =
        jdbc.queryForObject("select created_at from posts where id = ?", OffsetDateTime.class, post);
    RECOMMEND.posts.add(new FakeRecommendService.Entry(post, at.toInstant()));
    return post;
  }

  private List<UUID> ids(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response)
        .path("items")
        .valueStream()
        .map(it -> UUID.fromString(it.path("id").asString()))
        .toList();
  }

  private String next(HttpResponse<String> response) {
    var cursor = body(response).path("nextCursor");
    return cursor.isNull() ? null : cursor.asString();
  }

  private List<UUID> everything(Member me, String q, int size) {
    var all = new ArrayList<UUID>();
    String cursor = null;
    do {
      var response = search(me, q, cursor, size);
      all.addAll(ids(response));
      cursor = next(response);
    } while (cursor != null);
    return all;
  }

  @Test
  void eachViewerFindsExactlyWhatTheyMayReadNewestFirst() {
    var author = named("An");
    var friend = named("Bạn");
    var stranger = named("Lạ");
    var blocked = named("Chặn");
    var locked = named("Khoá");
    USERS.befriend(author.id(), friend.id());
    USERS.block(author.id(), blocked.id());
    var mark = unique();
    var text = "Đà Lạt " + mark;
    var open = indexed(written(author, text, "PUBLIC", Duration.ofMinutes(9)));
    var friends = indexed(written(author, text, "FRIENDS", Duration.ofMinutes(8)));
    var mine = indexed(written(author, text, "ONLY_ME", Duration.ofMinutes(7)));
    var broken = indexed(written(author, text, "PUBLIC", Duration.ofMinutes(6)));
    jdbc.update("update posts set broken = true where id = ?", broken);
    var waiting = indexed(written(author, text, "PUBLIC", Duration.ofMinutes(5)));
    unpublished(waiting);
    var ofLocked = indexed(written(locked, text, "PUBLIC", Duration.ofMinutes(4)));
    USERS.lock(locked.id());
    var share = sharedBy(open, friend, Duration.ofMinutes(3));
    jdbc.update("update posts set body = ? where id = ?", "nhớ " + mark, share);
    indexed(share);
    // Chỉ mục còn giữ bài đã xoá.
    RECOMMEND.posts.add(new FakeRecommendService.Entry(UUID.randomUUID(), Instant.now()));
    var q = "da lat " + mark;

    assertThat(everything(author, q, 2)).containsExactly(broken, mine, friends, open);
    assertThat(everything(friend, q, 2)).containsExactly(friends, open);
    assertThat(everything(stranger, q, 2)).containsExactly(open);
    assertThat(everything(blocked, q, 2)).isEmpty();
    // Bài chia sẻ tìm theo lời viết của người chia sẻ, không theo chữ của bài gốc.
    assertThat(everything(stranger, mark, 1)).containsExactly(share, open);
    assertThat(everything(stranger, "nho " + mark, 10)).containsExactly(share);
  }

  @Test
  void theLiveTextMustHoldEveryWordWholeWhateverTheIndexSays() {
    var author = named("An");
    var mark = unique();
    var post = indexed(written(author, "Đà Nẵng mùa hè #BiểnĐẹp @[1] " + mark));
    var reader = named("Đọc");

    for (var q : List.of("da nang " + mark, "HÈ Mùa " + mark, "bien dep " + mark)) {
      var found = ids(search(reader, q, null, null));
      if (q.startsWith("bien dep")) {
        // Thẻ viết liền là một từ.
        assertThat(found).as(q).isEmpty();
      } else {
        assertThat(found).as(q).containsExactly(post);
      }
    }
    assertThat(ids(search(reader, "biendep " + mark, null, null))).containsExactly(post);
    assertThat(ids(search(reader, "nan " + mark, null, null))).isEmpty();
    assertThat(ids(search(reader, "1 " + mark, null, null))).isEmpty();
  }

  @Test
  void theIndexGetsTheWordsAndTheCircleWithTheServiceToken() {
    var me = named("Tôi");
    var friend = named("Bạn");
    var blocked = named("Chặn");
    USERS.befriend(me.id(), friend.id());
    USERS.block(me.id(), blocked.id());

    assertThat(ids(search(me, "  Đà LẠT, đà  ", null, 7))).isEmpty();

    assertThat(RECOMMEND.calls).hasSize(1);
    var call = RECOMMEND.calls.getFirst();
    assertThat(call.path()).isEqualTo("/internal/search/posts");
    assertThat(call.authorization()).isEqualTo("Bearer service-token");
    var sent = call.body();
    assertThat(sent.path("words").valueStream().map(JsonNode::asString))
        .containsExactly("da", "lat");
    assertThat(sent.path("viewerId").asString()).isEqualTo(me.id().toString());
    assertThat(sent.path("friendIds").valueStream().map(JsonNode::asString))
        .containsExactly(friend.id().toString());
    assertThat(sent.path("excludedAuthorIds").valueStream().map(JsonNode::asString))
        .containsExactly(blocked.id().toString());
    assertThat(sent.path("after").isNull()).isTrue();
    assertThat(sent.path("size").asInt()).isEqualTo(14);
  }

  @Test
  void aPageMayBeShortWithACursorAfterFiveRoundsAndThenGoesOn() {
    var author = named("An");
    var reader = named("Đọc");
    var mark = unique();
    var last = indexed(written(author, mark, "PUBLIC", Duration.ofHours(2)));
    var hidden =
        IntStream.range(0, 25)
            .mapToObj(
                i -> indexed(written(author, mark, "ONLY_ME", Duration.ofMinutes(60 - i))))
            .toList();
    var first = indexed(written(author, mark));
    assertThat(hidden).hasSize(25);

    var page = search(reader, mark, null, 2);

    // 5 lượt, mỗi lượt 4 mã: đọc 20 mã đầu.
    assertThat(ids(page)).containsExactly(first);
    assertThat(next(page)).isNotNull();
    assertThat(RECOMMEND.calls).hasSize(5);
    var second = search(reader, mark, next(page), 2);
    assertThat(ids(second)).containsExactly(last);
    assertThat(next(second)).isNull();
    assertThat(body(second).has("total")).isFalse();
  }

  @Test
  void aCursorStandsAtTheLastIdReadFromTheIndexToTheMicrosecond() {
    var author = named("An");
    var mark = unique();
    var at = ago(Duration.ofHours(1));
    var posts = new ArrayList<UUID>();
    for (int i = 0; i < 4; i++) {
      var post = written(author, mark);
      jdbc.update("update posts set created_at = ? where id = ?", at.plusNanos(i * 1000L), post);
      posts.addFirst(indexed(post));
    }

    assertThat(everything(author, mark, 1)).containsExactlyElementsOf(posts);
  }

  @Test
  void aBadQuerySizeOrCursorIs400() {
    var me = named("Tôi");
    for (var response :
        List.of(
            search(me, "a", null, null),
            search(me, "a".repeat(101), null, null),
            search(me, "?!…", null, null),
            search(me, "<>", null, null),
            search(me, null, null, null),
            search(me, "da lat", "hỏng", null),
            search(me, "da lat", null, 0),
            search(me, "da lat", null, 21))) {
      assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
    assertThat(RECOMMEND.calls).isEmpty();
  }

  @Test
  void recommendServiceFailingOrHangingIs503AndOnlySearch() {
    var me = named("Tôi");
    var mark = unique();
    var post = indexed(written(me, mark));

    RECOMMEND.status = 503;
    unavailable(search(me, mark, null, null));
    RECOMMEND.status = 500;
    unavailable(search(me, mark, null, null));
    RECOMMEND.status = 0;
    RECOMMEND.delayMillis = 4000;
    long started = System.nanoTime();
    unavailable(search(me, mark, null, null));
    assertThat(since(started)).isBetween(Duration.ofMillis(1400), Duration.ofSeconds(3));
    assertThat(view(me, post).statusCode()).isEqualTo(200);

    RECOMMEND.delayMillis = 0;
    assertThat(ids(search(me, mark, null, null))).containsExactly(post);
  }

  private void unavailable(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(503);
    assertThat(code(response)).isEqualTo("SEARCH_UNAVAILABLE");
  }
}
