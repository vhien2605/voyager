package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.mongodb.client.model.Updates;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-006: API nội bộ cho recommend-service; chỉ token dịch vụ đúng quyền. */
class InternalMessageIntegrationTest extends GroupTestSupport {
  private static final String LOOKUP = "/internal/messages/lookup";
  private static final String CHANGES = "/internal/messages/changes";
  private static final String REMOVED = "/internal/conversations/removed";

  private final String token = serviceToken("messages.internal.read");

  private HttpResponse<String> lookup(String bearer, Object ids) {
    return send("POST", LOOKUP, bearer, json.writeValueAsString(Map.of("ids", ids)));
  }

  private static Map<String, Object> id(String conversation, long seq) {
    return Map.of("conversationId", conversation, "seq", seq);
  }

  private JsonNode ok(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response);
  }

  /** Mọi trang từ {@code since}, chỉ giữ tin của cuộc này. */
  private List<JsonNode> changes(Instant since, String conversation, int size) {
    var seen = new ArrayList<JsonNode>();
    var query = "?since=" + since + "&size=" + size;
    while (query != null) {
      var page = ok(call("GET", CHANGES + query, token));
      assertThat(page.path("items").size()).isLessThanOrEqualTo(size);
      page.path("items")
          .forEach(
              it -> {
                if (it.path("conversationId").asString().equals(conversation)) {
                  seen.add(it);
                }
              });
      var next = page.path("next");
      query =
          next.isNull()
              ? null
              : "?since=%s&afterId=%s&size=%d"
                  .formatted(
                      next.path("since").asString(), next.path("afterId").asString(), size);
    }
    return seen;
  }

  @Test
  void onlyTheServiceTokenWithItsScopeGetsIn() {
    var chat = chat();
    var user = chat.a().token();
    var moderator = token(chat.a().id(), KEY, List.of("USER", "MODERATOR"), 3600);
    var otherScope = serviceToken("social.internal.read");
    var ids = List.of(id(chat.id(), 1));
    var now = Instant.now();

    for (var path : List.of(LOOKUP, CHANGES + "?since=" + now + "&size=1", REMOVED + "?since=" + now)) {
      var method = path.equals(LOOKUP) ? "POST" : "GET";
      var body = path.equals(LOOKUP) ? json.writeValueAsString(Map.of("ids", ids)) : null;
      var anonymous = send(method, path, null, body);
      assertThat(anonymous.statusCode()).as(path).isEqualTo(401);
      assertThat(code(anonymous)).isEqualTo("UNAUTHENTICATED");
      for (var bearer : List.of(user, moderator, otherScope)) {
        var refused = send(method, path, bearer, body);
        assertThat(refused.statusCode()).as(path).isEqualTo(403);
        assertThat(code(refused)).isEqualTo("FORBIDDEN");
      }
      assertThat(send(method, path, token, body).statusCode()).as(path).isEqualTo(200);
    }
  }

  @Test
  void lookupAndChangesGiveTheTextAsItIsNow() {
    var since = Instant.now().minusSeconds(1).truncatedTo(ChronoUnit.MILLIS);
    var chat = chat();
    post(chat.a(), chat.id(), "còn đây");
    post(chat.a(), chat.id(), "sẽ thu hồi");
    assertThat(recall(chat.a(), chat.id(), 2).statusCode()).isEqualTo(204);

    var items =
        ok(lookup(token, List.of(id(chat.id(), 1), id(chat.id(), 2), id(chat.id(), 9))))
            .path("items");

    // Tin không tồn tại thì không có trong danh sách.
    assertThat(items).hasSize(2);
    for (var item : items) {
      assertThat(item.propertyNames())
          .containsExactlyInAnyOrder("conversationId", "seq", "sentAt", "text");
      assertThat(item.path("conversationId").asString()).isEqualTo(chat.id());
      assertThat(Instant.parse(item.path("sentAt").asString())).isAfter(since);
      if (item.path("seq").asLong() == 1) {
        assertThat(item.path("text").asString()).isEqualTo("còn đây");
      } else {
        assertThat(item.path("text").isNull()).isTrue();
      }
    }
    var changed = changes(since, chat.id(), 500);
    // Cũ nhất trước: tin thu hồi vừa đổi nên đứng sau.
    assertThat(changed).extracting(it -> it.path("seq").asLong()).containsExactly(1L, 2L);
    assertThat(changed.get(1).path("text").isNull()).isTrue();
  }

  @Test
  void pagingLosesNothingWhenManyMessagesChangedAtTheSameTime() {
    var chat = chat();
    for (int seq = 1; seq <= 30; seq++) {
      insert(chat.id(), seq, chat.a(), "TEXT", "cùng lúc " + seq);
    }
    var same = Instant.parse("2100-01-01T00:00:00Z");
    collection("messages")
        .updateMany(ofConversation(chat.id()), Updates.set("changedAt", Date.from(same)));

    var changed = changes(same, chat.id(), 7);

    assertThat(changed)
        .extracting(it -> it.path("seq").asLong())
        .containsExactlyInAnyOrderElementsOf(LongStream.rangeClosed(1, 30).boxed().toList());
  }

  @Test
  void aConversationWithNobodyLeftIsReported() {
    var since = Instant.now().minusSeconds(1).truncatedTo(ChronoUnit.MILLIS);
    var me = member();
    var friends = friendsOf(me, 2);
    var group = newGroup(me, friends);
    var kept = newGroup(me, friends);
    for (var it : List.of(me, friends.get(0), friends.get(1))) {
      assertThat(leave(it, group).statusCode()).isEqualTo(204);
    }

    var removed = new ArrayList<String>();
    ok(call("GET", REMOVED + "?since=" + since, token))
        .path("conversationIds")
        .forEach(it -> removed.add(it.asString()));

    assertThat(removed).contains(group).doesNotContain(kept);
  }

  @Test
  void requestsOutsideTheLimitsAreRefused() {
    var one = id(UUID.randomUUID().toString(), 1);

    for (var ids : List.of(List.of(), java.util.Collections.nCopies(101, one))) {
      var response = lookup(token, ids);
      assertThat(response.statusCode()).isEqualTo(400);
      assertThat(body(response).path("field").asString()).isEqualTo("ids");
    }
    assertThat(ok(lookup(token, java.util.Collections.nCopies(100, one))).path("items")).isEmpty();
    for (int size : new int[] {0, 501}) {
      var response = call("GET", CHANGES + "?since=" + Instant.now() + "&size=" + size, token);
      assertThat(response.statusCode()).isEqualTo(400);
      assertThat(body(response).path("field").asString()).isEqualTo("size");
    }
  }
}
