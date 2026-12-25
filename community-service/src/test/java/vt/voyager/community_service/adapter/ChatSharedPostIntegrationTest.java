package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-030: thẻ bài trong chat. */
class ChatSharedPostIntegrationTest extends PostShareTestSupport {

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
    return jdbc.queryForObject(
        "select count(*) from messages where conversation_id = ?::uuid", Long.class, conversation);
  }

  private UUID column(String conversation, long seq) {
    return jdbc.queryForObject(
        "select shared_post_id from messages where conversation_id = ?::uuid and seq = ?",
        UUID.class,
        conversation,
        seq);
  }

  private JsonNode lastMessage(Member me) {
    return body(list(me, "")).path("items").get(0).path("lastMessage");
  }

  @Test
  void aMessageCarriesOnlyTheIdAndEveryReaderGetsTheirOwnCard() {
    var room = room();
    var original = original(room.a(), PostVisibility.FRIENDS);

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
    assertThat(page.body()).doesNotContain(SECRET_TEXT, SECRET_NAME, room.a().id().toString());
    var forC = cards(room.c(), original);
    assertThat(body(forC).path("items").get(0).path("available").asBoolean()).isFalse();
    assertThat(forC.body())
        .isEqualTo("{\"items\":[{\"id\":\"" + original + "\",\"available\":false,\"post\":null}]}");
    assertThat(card(room.b(), original).path("post").path("text").asString())
        .isEqualTo(SECRET_TEXT);
    // Gửi vào chat không tính là chia sẻ.
    assertThat(shareCount(original)).isZero();
    assertThat(postsOf(room.b())).isZero();
  }

  @Test
  void sendingASharedPostSendsItsOriginalAndTheOriginalRightCounts() {
    var room = room();
    var d = named("Dung");
    var original = original(room.a(), PostVisibility.FRIENDS);
    var ofB = shared(room.b(), original);

    var message = sent(sendPost(room.b(), room.id(), "", ofB));

    assertThat(message.path("sharedPostId").asString()).isEqualTo(original.toString());
    assertThat(column(room.id(), 1)).isEqualTo(original);
    // C xem được bài của B nhưng không xem được bài gốc.
    var refused = sendPost(room.c(), room.id(), "", ofB);
    assertThat(refused.statusCode()).isEqualTo(404);
    assertThat(refused.body()).isEqualTo(view(d, UUID.randomUUID()).body());
    assertThat(messagesIn(room.id())).isEqualTo(1);
  }

  @Test
  void refusedMessagesSaveNothingAndTheChatRightsComeFirst() {
    var room = room();
    var hidden = stored(room.a(), PostVisibility.ONLY_ME);
    var visible = stored(room.a(), PostVisibility.PUBLIC);
    var moderator = moderator();
    USERS.befriend(moderator.id(), room.c().id());
    USERS.block(room.a().id(), moderator.id());
    var moderatorChat = body(open(moderator, room.c().id())).path("id").asString();

    for (var post : List.of(hidden, UUID.randomUUID())) {
      var refused = sendPost(room.b(), room.id(), "xem", post);
      assertThat(refused.statusCode()).isEqualTo(404);
      assertThat(code(refused)).isEqualTo("POST_UNAVAILABLE");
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
    var post = stored(room.a(), PostVisibility.PUBLIC);
    var request = message(UUID.randomUUID(), "", post);
    var first = sent(send(room.b(), room.id(), request));

    delete(room.a(), post);
    var again = send(room.b(), room.id(), request);

    assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
    assertThat(body(again)).isEqualTo(first);
    assertThat(messagesIn(room.id())).isEqualTo(1);
    assertThat(card(room.b(), post).path("available").asBoolean()).isFalse();
  }

  @Test
  void theListAndTheQuoteSayItIsAPostSearchIgnoresItAndRecallForgetsIt() {
    var room = room();
    var post = original(room.a(), PostVisibility.PUBLIC);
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

  /** ADR-009: thêm cột mà không viết lại bảng tin (V7 từng khoá bảng cả phút). */
  @Test
  void theNewColumnDoesNotRewriteTheMessagesTable() {
    var schema = "migration_v13";
    var flyway =
        Flyway.configure()
            .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
            .schemas(schema);
    jdbc.execute("drop schema if exists " + schema + " cascade");
    // Số bản trước 13 tuỳ các nhánh đã ghép.
    var thirteen = MigrationVersion.fromVersion("13");
    var previous =
        Arrays.stream(flyway.load().info().all())
            .map(MigrationInfo::getVersion)
            .filter(it -> it.compareTo(thirteen) < 0)
            .reduce((older, newer) -> newer)
            .orElseThrow();
    flyway.target(previous).load().migrate();
    var file = "select pg_relation_filenode('" + schema + ".messages')";
    var before = jdbc.queryForObject(file, Long.class);

    var result = flyway.target("13").load().migrate();

    assertThat(result.migrationsExecuted).isEqualTo(1);
    assertThat(jdbc.queryForObject(file, Long.class)).isEqualTo(before);
    jdbc.execute("drop schema " + schema + " cascade");
  }
}
