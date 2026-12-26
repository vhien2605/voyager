package vt.voyager.messaging_service.adapter;

import org.bson.Document;
import java.time.Duration;
import java.util.function.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.client.discovery.simple.SimpleDiscoveryProperties;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-030: thẻ bài trong chat. */
class ChatSharedPostIntegrationTest extends ApiTestSupport {
  private static final String SECRET_NAME = "Tác Giả Gốc";

  @Autowired SimpleDiscoveryProperties discovery;

  private Member named(String name) {
    var member = member();
    USERS.name(member.id(), name);
    return member;
  }

  private Member moderator() {
    var id = UUID.randomUUID();
    return new Member(id, token(id, KEY, List.of("USER", "MODERATOR"), 3600));
  }

  /** Bài của community-service giả: ai xem được do {@code visible} quyết. */
  private UUID stored(Predicate<UUID> visible) {
    var id = UUID.randomUUID();
    USERS.post(id, id, visible);
    return id;
  }

  private static Predicate<UUID> only(Member... viewers) {
    var ids = Arrays.stream(viewers).map(Member::id).toList();
    return ids::contains;
  }

  /** B là bạn của A và của C; C là người lạ với A. */
  private record Room(Member a, Member b, Member c, String id) {}

  private Room room() {
    var a = named(SECRET_NAME);
    var b = named("Bình");
    var c = named("Chi");
    USERS.befriend(a.id(), b.id());
    USERS.befriend(b.id(), c.id());
    var id = body(open(b, c.id())).path("id").asString();
    return new Room(a, b, c, id);
  }

  private static Map<String, Object> message(UUID clientId, String text, Object sharedPostId) {
    var body = new LinkedHashMap<String, Object>();
    body.put("clientMessageId", clientId);
    body.put("text", text);
    body.put("sharedPostId", sharedPostId);
    return body;
  }

  private HttpResponse<String> send(Member me, String conversation, Map<String, Object> body) {
    return send(
        "POST",
        BASE + "/" + conversation + "/messages",
        me.token(),
        json.writeValueAsString(body));
  }

  private HttpResponse<String> sendPost(Member me, String conversation, String text, UUID post) {
    return send(me, conversation, message(UUID.randomUUID(), text, post));
  }

  private JsonNode sent(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return body(response);
  }

  private long messagesIn(String conversation) {
    return count("messages", conversation);
  }

  private UUID column(String conversation, long seq) {
    var content = messages(conversation).get((int) seq - 1).get("content", Document.class);
    return content == null ? null : content.get("sharedPostId", UUID.class);
  }

  private JsonNode lastMessage(Member me) {
    return body(list(me, "")).path("items").get(0).path("lastMessage");
  }

  @Test
  void aMessageCarriesOnlyTheIdAndEveryReaderGetsTheirOwnCard() {
    var room = room();
    var original = stored(only(room.a(), room.b()));

    var onlyCard = sent(send(room.b(), room.id(), message(UUID.randomUUID(), null, original)));
    var withText = sent(sendPost(room.b(), room.id(), "xem này", original));

    assertThat(onlyCard.path("sharedPostId").asString()).isEqualTo(original.toString());
    assertThat(onlyCard.path("kind").asString()).isEqualTo("TEXT");
    assertThat(onlyCard.path("text").asString()).isEmpty();
    assertThat(withText.path("text").asString()).isEqualTo("xem này");
    var page = read(room.c(), room.id(), "");
    assertThat(body(page).path("items").get(0).path("sharedPostId").asString())
        .isEqualTo(original.toString());
    // Câu trả lời của chat chỉ có mã; thẻ thì theo quyền của người hỏi.
    assertThat(page.body()).doesNotContain(SECRET_NAME, room.a().id().toString());
  }

  @Test
  void sendingASharedPostSendsItsOriginalAndTheOriginalRightCounts() {
    var room = room();
    var original = stored(only(room.a(), room.b()));
    var ofB = UUID.randomUUID();
    USERS.post(ofB, original, id -> true);

    var message = sent(sendPost(room.b(), room.id(), "", ofB));

    assertThat(message.path("sharedPostId").asString()).isEqualTo(original.toString());
    assertThat(column(room.id(), 1)).isEqualTo(original);
    // C xem được bài của B nhưng không xem được bài gốc.
    var refused = sendPost(room.c(), room.id(), "", ofB);
    assertThat(refused.statusCode()).isEqualTo(404);
    // Như khi bài không hề tồn tại.
    assertThat(refused.body())
        .isEqualTo(sendPost(room.c(), room.id(), "", UUID.randomUUID()).body());
    assertThat(messagesIn(room.id())).isEqualTo(1);
  }

  @Test
  void refusedMessagesSaveNothingAndTheChatRightsComeFirst() {
    var room = room();
    var hidden = stored(only(room.a()));
    var moderator = moderator();
    var visible = stored(viewer -> !viewer.equals(moderator.id()));
    USERS.befriend(moderator.id(), room.c().id());
    USERS.block(room.a().id(), moderator.id());
    var moderatorChat = body(open(moderator, room.c().id())).path("id").asString();

    for (var post : List.of(hidden, UUID.randomUUID())) {
      var refused = sendPost(room.b(), room.id(), "xem", post);
      assertThat(refused.statusCode()).isEqualTo(404);
      assertThat(code(refused)).isEqualTo("POST_UNAVAILABLE");
      assertThat(body(refused).path("detail").asString()).isEqualTo("Bài viết không còn xem được");
    }
    assertThat(code(sendPost(moderator, moderatorChat, "", visible))).isEqualTo("POST_UNAVAILABLE");
    var files = message(UUID.randomUUID(), "", hidden);
    files.put("attachmentIds", List.of(UUID.randomUUID()));
    var both = send(room.b(), room.id(), files);
    assertThat(both.statusCode()).isEqualTo(400);
    assertThat(body(both).path("field").asString()).isEqualTo("attachmentIds");
    var broken = send(room.b(), room.id(), message(UUID.randomUUID(), "x", "không-phải-mã"));
    assertThat(broken.statusCode()).isEqualTo(400);

    var outsider = sendPost(room.a(), room.id(), "", hidden);
    assertThat(code(outsider)).isEqualTo("NOT_FOUND");
    USERS.unfriend(room.b().id(), room.c().id());
    redis.delete(messageableKey(room.b(), room.c()));
    var unfriended = sendPost(room.b(), room.id(), "", UUID.randomUUID());
    assertThat(unfriended.statusCode()).isEqualTo(403);
    assertThat(code(unfriended)).isEqualTo("NOT_MESSAGEABLE");
    assertThat(messagesIn(room.id())).isZero();
  }

  @Test
  void sendingTheSameMessageAgainReturnsItEvenWhenThePostIsGone() {
    var room = room();
    var post = stored(id -> true);
    var request = message(UUID.randomUUID(), "", post);
    var first = sent(send(room.b(), room.id(), request));

    USERS.removePost(post);
    var again = send(room.b(), room.id(), request);

    assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
    assertThat(body(again)).isEqualTo(first);
    assertThat(messagesIn(room.id())).isEqualTo(1);
  }

  @Test
  void theListAndTheQuoteSayItIsAPostSearchIgnoresItAndRecallForgetsIt() {
    var room = room();
    var post = stored(id -> true);
    var first = sent(sendPost(room.b(), room.id(), "", post));

    assertThat(lastMessage(room.c()).path("attachment").asString()).isEqualTo("POST");
    assertThat(lastMessage(room.c()).path("attachments").asInt(-1)).isZero();
    var answer = sent(reply(room.c(), room.id(), "trả lời thẻ", 1));
    assertThat(answer.path("replyTo").path("attachment").asString()).isEqualTo("POST");
    assertThat(answer.path("sharedPostId").isNull()).isTrue();
    assertThat(lastMessage(room.c()).path("attachment").isNull()).isTrue();
    var found =
        send(
            "POST",
            BASE + "/search",
            room.b().token(),
            json.writeValueAsString(Map.of("q", post.toString().substring(0, 8))));
    assertThat(body(found).path("messages").size()).isZero();

    assertThat(recall(room.b(), room.id(), first.path("seq").asLong()).statusCode())
        .isEqualTo(204);

    assertThat(column(room.id(), 1)).isNull();
    var recalled = body(message(room.c(), room.id(), 1));
    assertThat(recalled.path("sharedPostId").isNull()).isTrue();
    var quote = body(message(room.c(), room.id(), 2)).path("replyTo");
    assertThat(quote.path("attachment").isNull()).isTrue();
    assertThat(quote.path("recalled").asBoolean()).isTrue();
  }

  @Test
  void anOldClientThatSendsNoPostWorksAsBefore() {
    var room = room();

    var message = sent(post(room.b(), room.id(), "chữ thường"));

    assertThat(message.has("sharedPostId")).isTrue();
    assertThat(message.path("sharedPostId").isNull()).isTrue();
    assertThat(lastMessage(room.c()).path("attachment").isNull()).isTrue();
    var empty = post(room.b(), room.id(), "  ");
    assertThat(body(empty).path("field").asString()).isEqualTo("text");
  }

  @Test
  void communityFailingOrHangingOrGoneGives503AndTheSameMessageWorksLater() {
    var room = room();
    var post = stored(id -> true);
    var request = message(UUID.randomUUID(), "xem", post);

    USERS.postStatus = 500;
    assertUnavailable(room, request);
    USERS.postStatus = 0;
    USERS.postDelayMillis = 10_000;
    assertUnavailable(room, request);
    USERS.postDelayMillis = 0;

    var all = discovery.getInstances();
    var community = all.remove("community-service");
    try {
      forgetInstances();
      assertUnavailable(room, request);
    } finally {
      all.put("community-service", community);
      forgetInstances();
    }

    assertThat(sent(send(room.b(), room.id(), request)).path("sharedPostId").asString())
        .isEqualTo(post.toString());
    assertThat(messagesIn(room.id())).isEqualTo(1);
  }

  /** Danh sách instance được nhớ 5 giây. */
  private static void forgetInstances() {
    pause(6000);
  }

  private void assertUnavailable(Room room, Map<String, Object> request) {
    long started = System.nanoTime();
    var response = send(room.b(), room.id(), request);
    assertThat(since(started)).isLessThan(Duration.ofSeconds(3));
    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(code(response)).isEqualTo("DEPENDENCY_UNAVAILABLE");
    assertThat(messagesIn(room.id())).isZero();
  }
}
