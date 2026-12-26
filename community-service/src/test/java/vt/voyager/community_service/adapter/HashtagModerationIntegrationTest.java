package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-012: gỡ hashtag khỏi thịnh hành và gợi ý, cho hiện lại. */
class HashtagModerationIntegrationTest extends SearchTestSupport {

  private HttpResponse<String> change(String action, Member me, String tag) {
    return send(
        "POST",
        "/api/moderation/hashtags/" + action,
        me == null ? null : me.token(),
        json.writeValueAsString(Map.of("tag", tag)));
  }

  private boolean hidden(Member me, String tag) {
    var response = change("status", me, tag);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response).path("hidden").asBoolean();
  }

  private List<String> trending(Member me) {
    var response = call("GET", "/api/hashtags/trending", me.token());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response)
        .path("items")
        .valueStream()
        .map(it -> it.path("tag").asString())
        .toList();
  }

  private List<String> suggested(Member me, String q) {
    var response =
        send(
            "POST",
            "/api/search/hashtags",
            me.token(),
            json.writeValueAsString(Map.of("q", q, "limit", 50)));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response)
        .path("items")
        .valueStream()
        .map(it -> it.path("tag").asString())
        .toList();
  }

  private List<Boolean> decisions(String tag) {
    return jdbc.queryForList(
        "select hidden from hashtag_decisions where tag = ? order by decided_at", Boolean.class, tag);
  }

  private void offered(String tag) {
    written(named("An"), "#" + tag);
    RECOMMEND.trending.add(new FakeRecommendService.Tag(tag, 3));
    RECOMMEND.hashtags.add(new FakeRecommendService.Tag(tag, 3));
  }

  @Test
  void hiddenAtTheNextLoadAndShownAgainWithOneLineForEachRealChange() {
    var tag = unique();
    offered(tag);
    var user = named("Người dùng");
    var moderator = moderator();
    assertThat(trending(user)).containsExactly(tag);
    assertThat(hidden(moderator, tag)).isFalse();

    // Thẻ có dấu và chữ hoa là cùng một thẻ.
    var accented = "Đ" + tag.substring(1);
    var folded = "d" + tag.substring(1);
    assertThat(change("hide", moderator, accented).statusCode()).isEqualTo(204);
    assertThat(hidden(moderator, folded)).isTrue();

    assertThat(change("hide", moderator, tag).statusCode()).isEqualTo(204);
    assertThat(change("hide", moderator, tag).statusCode()).isEqualTo(204);
    assertThat(trending(user)).isEmpty();
    assertThat(suggested(user, "#" + tag)).isEmpty();
    assertThat(RECOMMEND.calls.getLast().body().path("excludedTags").valueStream())
        .extracting(JsonNode::asString)
        .contains(tag);
    assertThat(decisions(tag)).containsExactly(true);
    assertThat(
            jdbc.queryForObject(
                "select moderator_id from hashtag_decisions where tag = ?", UUID.class, tag))
        .isEqualTo(moderator.id());

    assertThat(change("show", moderator, tag).statusCode()).isEqualTo(204);
    assertThat(change("show", moderator, tag).statusCode()).isEqualTo(204);
    assertThat(trending(user)).containsExactly(tag);
    assertThat(suggested(user, tag)).containsExactly(tag);
    assertThat(decisions(tag)).containsExactly(true, false);
  }

  @Test
  void showingATagThatWasNeverHiddenWritesNoLine() {
    var tag = unique();

    assertThat(change("show", moderator(), tag).statusCode()).isEqualTo(204);

    assertThat(decisions(tag)).isEmpty();
  }

  @Test
  void onlyAModeratorWhoseRoleStillHolds() {
    var tag = unique();
    for (var action : List.of("hide", "show", "status")) {
      assertThat(change(action, null, tag).statusCode()).isEqualTo(401);
      assertThat(change(action, named("Thường"), tag).statusCode()).isEqualTo(403);
    }
    var admin = new Member(UUID.randomUUID(), token(UUID.randomUUID(), KEY, List.of("ADMIN"), 300));
    assertThat(change("status", admin, tag).statusCode()).isEqualTo(200);
    var revoked = moderator();
    redis
        .opsForValue()
        .set("revoked:user:" + revoked.id(), "2999-01-01T00:00:00Z", Duration.ofMinutes(1));

    assertThat(change("hide", revoked, tag).statusCode()).isEqualTo(401);
    assertThat(decisions(tag)).isEmpty();
  }

  @Test
  void aBadTagIs400() {
    var moderator = moderator();
    for (var tag : List.of("", "a", "#danang", "da nang", "123")) {
      for (var action : List.of("hide", "show", "status")) {
        var response = change(action, moderator, tag);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
      }
    }
  }

  @Test
  void twentyHidingAtOnceWriteOneLine() throws Exception {
    var tag = unique();
    var moderators = IntStream.range(0, 20).mapToObj(i -> moderator()).toList();

    var codes =
        together(
            moderators.stream()
                .<Callable<Integer>>map(it -> () -> change("hide", it, tag).statusCode())
                .toList());

    assertThat(codes).containsOnly(204);
    assertThat(decisions(tag)).containsExactly(true);
  }

  @Test
  void hidingAndShowingAtOnceLeaveALogThatAlternatesAndEndsAtTheState() throws Exception {
    for (int round = 0; round < 3; round++) {
      var tag = unique();
      var tasks = new ArrayList<Callable<Integer>>();
      for (int i = 0; i < 20; i++) {
        var action = i % 2 == 0 ? "hide" : "show";
        var me = moderator();
        tasks.add(() -> change(action, me, tag).statusCode());
      }

      assertThat(together(tasks)).containsOnly(204);

      var state =
          jdbc.queryForObject(
              "select hidden from hashtag_moderations where tag = ?", Boolean.class, tag);
      var log =
          jdbc.queryForList(
              "select hidden from hashtag_decisions where tag = ? order by decided_at", Boolean.class, tag);
      assertThat(log).isNotEmpty();
      for (int i = 0; i < log.size(); i++) {
        assertThat(log.get(i)).as("dòng " + i + " của " + log).isEqualTo(i % 2 == 0);
      }
      assertThat(log.getLast()).isEqualTo(state);
    }
  }
}
