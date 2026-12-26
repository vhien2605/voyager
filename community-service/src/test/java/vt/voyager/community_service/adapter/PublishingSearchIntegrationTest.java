package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * TC-005, N28: bài đi qua Saga thật đối chiếu với tìm bài, hashtag và API nội bộ. Chỉ mục giả trả
 * mọi thứ test đặt vào, nên việc che là của community-service.
 */
class PublishingSearchIntegrationTest extends PublishingTestSupport {

  /** Chỉ mục giả giữ bài và thẻ, kể cả thứ chưa được phép hiện. */
  private void offered(String tag, String... posts) {
    for (var post : posts) {
      var at =
          jdbc.queryForObject(
              "select created_at from posts where id = ?::uuid", OffsetDateTime.class, post);
      RECOMMEND.posts.add(
          new FakeRecommendService.Entry(UUID.fromString(post), at.toInstant()));
    }
    RECOMMEND.hashtags.add(new FakeRecommendService.Tag(tag, 9));
    RECOMMEND.trending.add(new FakeRecommendService.Tag(tag, 9));
  }

  private List<String> strings(HttpResponse<String> response, String field) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response)
        .path("items")
        .valueStream()
        .map(it -> it.path(field).asString())
        .toList();
  }

  private List<String> found(Member me, String q) {
    return strings(send("POST", "/api/search/posts", me.token(), json.writeValueAsString(Map.of("q", q))), "id");
  }

  private List<String> page(Member me, String tag) {
    return strings(send("POST", "/api/hashtags/posts", me.token(), json.writeValueAsString(Map.of("tag", tag))), "id");
  }

  private List<String> suggested(Member me, String tag) {
    return strings(
        send("POST", "/api/search/hashtags", me.token(), json.writeValueAsString(Map.of("q", tag, "limit", 10))),
        "tag");
  }

  private List<String> trending(Member me) {
    return strings(call("GET", "/api/hashtags/trending", me.token()), "tag");
  }

  /** Dòng của đúng thẻ này trong số người theo hashtag; {@code null} là thẻ không được đếm. */
  private JsonNode activity(String tag) {
    var request = new LinkedHashMap<String, Object>();
    request.put("after", tag.substring(0, tag.length() - 1));
    request.put("size", 1);
    var response =
        send("POST", "/internal/hashtags/activity", serviceToken("posts.index.read"), json.writeValueAsString(request));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response)
        .path("items")
        .valueStream()
        .filter(it -> it.path("tag").asString().equals(tag))
        .findFirst()
        .orElse(null);
  }

  private List<JsonNode> copies(String... posts) {
    var response =
        send(
            "POST",
            "/internal/posts/copies",
            serviceToken("posts.index.read"),
            json.writeValueAsString(Map.of("ids", List.of(posts))));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response).path("items").valueStream().toList();
  }

  @Test
  void waitingAndCancelledPostsReachNobodyThroughSearchOrHashtags() {
    var me = author();
    var friend = member();
    var stranger = member();
    USERS.befriend(me.id(), friend.id());
    var tag = SearchTestSupport.unique();
    var text = "bãi biển #" + tag;
    var cancelled = created(me, text, "PUBLIC");
    reject(cancelled);
    var waiting = created(me, text, "PUBLIC");
    offered(tag, cancelled, waiting);

    for (var other : List.of(friend, stranger)) {
      assertThat(found(other, "bai bien " + tag)).isEmpty();
      assertThat(page(other, tag)).isEmpty();
      assertThat(suggested(other, tag)).isEmpty();
      assertThat(trending(other)).doesNotContain(tag);
    }
    // Tìm bài chỉ có bài đã hiện, cả với người đăng; trang hashtag vẫn cho họ thấy bài của mình.
    assertThat(found(me, tag)).isEmpty();
    assertThat(page(me, tag)).containsExactly(waiting, cancelled);
    assertThat(activity(tag)).isNull();

    index(waiting);

    assertThat(found(stranger, tag)).containsExactly(waiting);
    assertThat(page(stranger, tag)).containsExactly(waiting);
    assertThat(suggested(stranger, tag)).containsExactly(tag);
    assertThat(trending(stranger)).contains(tag);
    assertThat(activity(tag).path("people").asInt()).isEqualTo(1);

    // Người chia sẻ chưa hiện không được tính.
    var sharer = author();
    var share = body("", "PUBLIC");
    share.put("sharedPostId", waiting);
    var shared = body(create(sharer, share)).path("id").asString();
    assertThat(activity(tag).path("people").asInt()).isEqualTo(1);
    assertThat(copies(waiting).getFirst().path("people").asInt()).isZero();
    index(shared);
    assertThat(activity(tag).path("people").asInt()).isEqualTo(2);
    assertThat(copies(waiting).getFirst().path("people").asInt()).isEqualTo(1);
  }

  @Test
  void theCopiesFollowTheSagaAndAWaitingEditShowsOnlyTheOldText() {
    var me = author();
    var friend = member();
    var stranger = member();
    USERS.name(friend.id(), "Bạn");
    USERS.befriend(me.id(), friend.id());
    var tag = SearchTestSupport.unique();
    var fresh = created(me, "bài mới #" + tag, "PUBLIC");

    var copy = copies(fresh).getFirst();
    assertThat(copy.path("published").asBoolean()).isFalse();
    assertThat(copy.path("live").path("text").asString()).isEqualTo("bài mới #" + tag);
    assertThat(copy.path("draft").isNull()).isTrue();

    index(fresh);
    var draftTag = SearchTestSupport.unique();
    var change = change(1, "chữ nháp @[1] #" + draftTag, "PUBLIC");
    change.put("mentions", List.of(Map.of("number", 1, "userId", friend.id())));
    edited(me, fresh, change);
    offered(draftTag, fresh);

    copy = copies(fresh).getFirst();
    assertThat(copy.path("published").asBoolean()).isTrue();
    assertThat(copy.path("version").asLong()).isEqualTo(versionWaiting(fresh));
    assertThat(copy.path("live").path("text").asString()).isEqualTo("bài mới #" + tag);
    // Đọc từ đúng Draft mà community-service ghi: chữ bỏ mã nhắc tên, thẻ đã bỏ dấu.
    assertThat(copy.path("draft").path("text").asString()).isEqualTo("chữ nháp   #" + draftTag);
    assertThat(copy.path("draft").path("hashtags").valueStream().map(JsonNode::asString))
        .containsExactly(draftTag);
    assertThat(found(stranger, "chu nhap")).doesNotContain(fresh);
    assertThat(found(stranger, "bai moi " + tag)).containsExactly(fresh);
    assertThat(page(stranger, draftTag)).isEmpty();
    assertThat(suggested(stranger, draftTag)).isEmpty();
    assertThat(trending(stranger)).doesNotContain(draftTag);
    assertThat(activity(draftTag)).isNull();

    assertThat(deletePost(me, fresh).statusCode()).isEqualTo(204);
    assertThat(copies(fresh)).isEmpty();
  }

  @Test
  void aWaitingEditThatWidensCarriesTheWiderVisibilityInTheCopy() {
    var me = author();
    var post = live(me, "riêng", "ONLY_ME");
    edited(me, post, change(1, "riêng", "PUBLIC"));

    var copy = copies(post).getFirst();

    assertThat(copy.path("visibility").asString()).isEqualTo("PUBLIC");
    assertThat(copy.path("draft").path("text").asString()).isEqualTo("riêng");
  }
}
