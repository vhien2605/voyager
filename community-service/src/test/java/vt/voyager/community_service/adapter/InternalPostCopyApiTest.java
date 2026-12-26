package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-001, phía community-service: nội dung cho recommend-service lập chỉ mục. */
class InternalPostCopyApiTest extends SearchTestSupport {
  private static final String PATH = "/internal/posts/copies";
  private static final String SCOPE = "posts.index.read";

  private HttpResponse<String> byIds(List<UUID> ids, String token) {
    return send("POST", PATH, token, json.writeValueAsString(Map.of("ids", ids)));
  }

  private JsonNode copy(UUID id) {
    var response = byIds(List.of(id), serviceToken(SCOPE));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(body(response).path("items").size()).isEqualTo(1);
    return body(response).path("items").get(0);
  }

  private static List<String> strings(JsonNode array) {
    return array.valueStream().map(JsonNode::asString).toList();
  }

  private void waiting(UUID post, String kind, String state, String draft) {
    jdbc.update(
        "insert into post_publishings (post_id, kind, state, version, deadline_at, draft, failed_at)"
            + " values (?, ?, ?, 2, now(), ?::jsonb,"
            + " case when ? = 'FAILED' then now() end)",
        post,
        kind,
        state,
        draft,
        state);
  }

  @Test
  void aCopyHasTheTextWithoutMentionCodesFoldedTagsAndThePeople() {
    var author = named("An");
    var id = written(author, "Chào@[1] Đà Lạt #ĐàLạt", "FRIENDS", Duration.ofHours(1));
    var twice = named("Hai lần");
    reacted(id, twice, Duration.ZERO);
    commented(id, twice, Duration.ZERO);
    commented(id, named("Bình luận"), Duration.ofDays(20));
    var comment = commented(id, author, Duration.ZERO);
    reacted(id, author, Duration.ZERO);
    reacted(id, comment, named("Chỉ thả ở bình luận"), Duration.ZERO);
    sharedBy(id, named("Chia sẻ"), Duration.ZERO);
    unpublished(sharedBy(id, named("Chia sẻ đang chờ"), Duration.ZERO));

    var copy = copy(id);

    assertThat(copy.path("id").asString()).isEqualTo(id.toString());
    assertThat(copy.path("version").asLong()).isEqualTo(1);
    assertThat(copy.path("authorId").asString()).isEqualTo(author.id().toString());
    assertThat(Instant.parse(copy.path("createdAt").asString()))
        .isEqualTo(
            jdbc.queryForObject(
                    "select created_at from posts where id = ?", OffsetDateTime.class, id)
                .toInstant());
    assertThat(copy.path("visibility").asString()).isEqualTo("FRIENDS");
    assertThat(copy.path("published").asBoolean()).isTrue();
    assertThat(copy.path("broken").asBoolean()).isFalse();
    assertThat(copy.path("shared").asBoolean()).isFalse();
    assertThat(copy.path("people").asInt()).isEqualTo(3);
    assertThat(copy.path("live").path("text").asString()).isEqualTo("Chào  Đà Lạt #ĐàLạt");
    assertThat(strings(copy.path("live").path("hashtags"))).containsExactly("dalat");
    assertThat(copy.has("draft")).isTrue();
    assertThat(copy.path("draft").isNull()).isTrue();
  }

  @Test
  void aWaitingEditAddsItsDraftAndTheWiderVisibility() {
    var author = named("An");
    var id = written(author, "cũ", "ONLY_ME", Duration.ZERO);
    var draft =
        "{\"text\":\"mới @[2] #Biển\",\"visibility\":\"PUBLIC\",\"attachmentIds\":[],"
            + "\"mentions\":[]}";
    waiting(id, "EDIT", "WAITING", draft);

    var copy = copy(id);

    assertThat(copy.path("visibility").asString()).isEqualTo("PUBLIC");
    assertThat(copy.path("live").path("text").asString()).isEqualTo("cũ");
    assertThat(copy.path("draft").path("text").asString()).isEqualTo("mới   #Biển");
    assertThat(strings(copy.path("draft").path("hashtags"))).containsExactly("bien");

    jdbc.update(
        "update post_publishings set state = 'FAILED', failed_at = now() where post_id = ?", id);
    var failed = copy(id);
    assertThat(failed.path("draft").isNull()).isTrue();
    assertThat(failed.path("visibility").asString()).isEqualTo("ONLY_ME");
  }

  @Test
  void aNewSharedBrokenPostSaysSoAndADeletedOneIsMissing() {
    var author = named("An");
    var original = written(author, "gốc");
    var id = sharedBy(original, author, Duration.ZERO);
    jdbc.update("update posts set broken = true, index_version = 7 where id = ?", id);
    unpublished(id);
    waiting(id, "NEW", "WAITING", null);

    var copy = copy(id);

    assertThat(copy.path("published").asBoolean()).isFalse();
    assertThat(copy.path("broken").asBoolean()).isTrue();
    assertThat(copy.path("shared").asBoolean()).isTrue();
    assertThat(copy.path("version").asLong()).isEqualTo(7);
    assertThat(copy.path("draft").isNull()).isTrue();
    var response = byIds(List.of(original, UUID.randomUUID()), serviceToken(SCOPE));
    assertThat(body(response).path("items").size()).isEqualTo(1);
  }

  @Test
  void readingByPagesMeetsEveryPostOnceInIdOrder() {
    var author = named("An");
    var written = new ArrayList<String>();
    for (int i = 0; i < 7; i++) {
      written.add(written(author, "bài " + i).toString());
    }

    var seen = new ArrayList<String>();
    String after = null;
    do {
      var response =
          call(
              "GET",
              PATH + "?limit=3" + (after == null ? "" : "&after=" + after),
              serviceToken(SCOPE));
      assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
      var items = body(response).path("items");
      assertThat(items.size()).isLessThanOrEqualTo(3);
      items.forEach(it -> seen.add(it.path("id").asString()));
      var next = body(response).path("next");
      after = next.isNull() ? null : next.asString();
    } while (after != null);

    var all = jdbc.queryForList("select id::text from posts order by id", String.class);
    assertThat(seen).containsExactlyElementsOf(all).containsAll(written);
  }

  @Test
  void badInputIs400() {
    var token = serviceToken(SCOPE);
    var tooMany = new ArrayList<UUID>();
    for (int i = 0; i < 101; i++) {
      tooMany.add(UUID.randomUUID());
    }
    for (var response :
        List.of(
            byIds(List.of(), token),
            byIds(tooMany, token),
            send("POST", PATH, token, "{}"),
            send("POST", PATH, token, "{\"ids\":[null]}"),
            call("GET", PATH, token),
            call("GET", PATH + "?limit=0", token),
            call("GET", PATH + "?limit=501", token))) {
      assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
  }

  @Test
  void onlyTheIndexScopeGetsInAndTheMessagingScopeDoesNot() {
    var post = written(named("An"), "bài");
    var user = named("Người dùng");
    var activity = "/internal/hashtags/activity";
    List<java.util.function.Function<String, HttpResponse<String>>> calls =
        List.of(
            token -> byIds(List.of(post), token),
            token -> call("GET", PATH + "?limit=1", token),
            token -> send("POST", activity, token, "{\"after\":null,\"size\":1}"));

    for (var call : calls) {
      assertThat(call.apply(null).statusCode()).isEqualTo(401);
      for (var token :
          List.of(
              user.token(),
              moderator().token(),
              serviceToken("posts.internal.read"),
              serviceToken("social.internal.read"))) {
        var response = call.apply(token);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(403);
        assertThat(code(response)).isEqualTo("FORBIDDEN");
      }
      assertThat(call.apply(serviceToken(SCOPE)).statusCode()).isEqualTo(200);
    }
    // Scope mới không mở đường của messaging-service.
    var original = "/internal/posts/" + post + "/original?viewerId=" + user.id();
    assertThat(call("GET", original, serviceToken(SCOPE)).statusCode()).isEqualTo(403);
    assertThat(call("GET", original, serviceToken("posts.internal.read")).statusCode())
        .isEqualTo(200);
  }
}
