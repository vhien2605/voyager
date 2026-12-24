package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

/** TC-001 (phần API), TC-002: mở cuộc trò chuyện riêng và nội dung tin. */
class DirectConversationIntegrationTest extends ApiTestSupport {

  @Test
  void openingTwiceGivesTheSameConversationWithBothMembers() {
    var pair = friends();

    var first = open(pair.a(), pair.b().id());
    var second = open(pair.a(), pair.b().id());

    assertThat(first.statusCode()).isEqualTo(200);
    var it = body(first);
    assertThat(body(second).path("id")).isEqualTo(it.path("id"));
    assertThat(it.path("kind").asString()).isEqualTo("DIRECT");
    assertThat(it.path("name").isNull()).isTrue();
    assertThat(it.path("version").asLong()).isZero();
    assertThat(it.path("lastSeq").asLong()).isZero();
    assertThat(it.path("canSend").asBoolean()).isTrue();
    assertThat(it.path("blockedByMe").asBoolean()).isFalse();
    assertThat(it.path("members")).hasSize(2);
    var ids = new ArrayList<String>();
    it.path("members")
        .forEach(
            m -> {
              ids.add(m.path("userId").asString());
              assertThat(m.path("role").asString()).isEqualTo("MEMBER");
              assertThat(m.path("deliveredSeq").asLong()).isZero();
              assertThat(m.path("readSeq").asLong()).isZero();
              assertThat(m.path("username").asString()).startsWith("u_");
              assertThat(m.path("displayName").asString()).isIn("An", "Bình");
              assertThat(m.path("avatar").path("url512").asString()).isEqualTo("/a/512");
              assertThat(m.path("avatar").path("url128").asString()).isEqualTo("/a/128");
            });
    assertThat(ids).containsExactlyInAnyOrder(pair.a().id().toString(), pair.b().id().toString());
  }

  @Test
  void strangersLockedAndUnknownAccountsAreRefusedWithOneBody() {
    var a = member();
    var stranger = member();
    var locked = member();
    var blocked = member();
    USERS.befriend(a.id(), locked.id());
    USERS.lock(locked.id());
    USERS.block(blocked.id(), a.id());

    var answers = new ArrayList<HttpResponse<String>>();
    for (var other : List.of(stranger.id(), locked.id(), blocked.id(), UUID.randomUUID())) {
      answers.add(open(a, other));
    }

    assertThat(answers).allSatisfy(it -> assertThat(it.statusCode()).isEqualTo(403));
    assertThat(code(answers.getFirst())).isEqualTo("NOT_MESSAGEABLE");
    assertThat(answers).extracting(HttpResponse::body).containsOnly(answers.getFirst().body());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from conversation_members where user_id = ?",
                Long.class,
                a.id()))
        .isZero();
  }

  @Test
  void theCallerOrAMalformedIdIsInvalid() {
    var a = member();

    for (var response :
        List.of(
            open(a, a.id()),
            send("POST", BASE + "/direct", a.token(), "{}"),
            send("POST", BASE + "/direct", a.token(), "{\"userId\":\"abc\"}"),
            send("POST", BASE + "/direct", a.token(), "not json"),
            call("GET", BASE + "/abc", a.token()))) {
      assertThat(response.statusCode()).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
  }

  @Test
  void textsOfTheAllowedSizesAreStoredExactlyAsTyped() {
    var chat = chat();
    String emoji = "😀".repeat(2000);
    var texts = List.of("a", "  " + "x".repeat(1996) + " \n", emoji);

    for (int i = 0; i < texts.size(); i++) {
      var response = post(chat.a(), chat.id(), texts.get(i));
      assertThat(response.statusCode()).isEqualTo(201);
      assertThat(body(response).path("seq").asLong()).isEqualTo(i + 1);
    }

    var page = body(read(chat.b(), chat.id(), ""));
    assertThat(page.path("items").valueStream().map(it -> it.path("text").asString()))
        .containsExactlyElementsOf(texts);
    assertThat(page.path("items").valueStream().map(it -> it.path("kind").asString()))
        .containsOnly("TEXT");
  }

  @Test
  void anEmojiNewerThanTheRuntimeIsSentAndReadBackUnchanged() {
    var chat = chat();
    String emoji = Character.toString(0x1FAEA);

    var sent = post(chat.a(), chat.id(), emoji);

    assertThat(sent.statusCode()).isEqualTo(201);
    assertThat(body(read(chat.b(), chat.id(), "")).path("items").get(0).path("text").asString())
        .isEqualTo(emoji);
  }

  @Test
  void textsThatAreEmptyTooLongOrBrokenAreRefused() {
    var chat = chat();
    var texts =
        List.of(
            "",
            "x".repeat(2001),
            "😀".repeat(2001),
            "   \n\t ",
            "\\u200B\\u200B",
            "a\\u0000b",
            "a\\ud800b",
            "a\\udc00");

    for (var text : texts) {
      // Ghép thẳng vào JSON để giữ nguyên chuỗi thoát.
      var escaped = text.contains("\\u") ? "\"" + text + "\"" : json.writeValueAsString(text);
      var response =
          send(
              "POST",
              BASE + "/" + chat.id() + "/messages",
              chat.a().token(),
              "{\"clientMessageId\":\"" + UUID.randomUUID() + "\",\"text\":" + escaped + "}");
      assertThat(response.statusCode()).as(text).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
      assertThat(body(response).path("field").asString()).isEqualTo("text");
    }
    for (var broken :
        List.of("{\"text\":\"hi\"}", "{\"clientMessageId\":\"" + UUID.randomUUID() + "\"}",
            "{\"clientMessageId\":\"1\",\"text\":\"hi\"}")) {
      var response =
          send("POST", BASE + "/" + chat.id() + "/messages", chat.a().token(), broken);
      assertThat(response.statusCode()).as(broken).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
    assertThat(count("messages", chat.id())).isZero();
  }

  @Test
  void theLongestMessageWrittenEntirelyInEscapesIsStillAccepted() {
    var chat = chat();
    String body =
        "{\"clientMessageId\":\""
            + UUID.randomUUID()
            + "\",\"text\":\""
            + "\\uD83D\\uDE00".repeat(2000)
            + "\"}";

    var response = send("POST", BASE + "/" + chat.id() + "/messages", chat.a().token(), body);

    assertThat(body.length()).isGreaterThan(24_000);
    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(body(response).path("text").asString()).isEqualTo("😀".repeat(2000));
  }

  /** Trường lạ dài, để chỉ giới hạn kích thước thân mới chặn được. */
  @Test
  void aBodyOver64KilobytesIsRefusedBeforeAnythingHappens() {
    var chat = chat();
    var other = member();
    USERS.befriend(chat.a().id(), other.id());
    String junk = ",\"junk\":\"" + "x".repeat(70 * 1024) + "\"}";

    var sent =
        send(
            "POST",
            BASE + "/" + chat.id() + "/messages",
            chat.a().token(),
            "{\"clientMessageId\":\"" + UUID.randomUUID() + "\",\"text\":\"hi\"" + junk);
    var opened =
        send(
            "POST",
            BASE + "/direct",
            chat.a().token(),
            "{\"userId\":\"" + other.id() + "\"" + junk);

    for (var response : List.of(sent, opened)) {
      assertThat(response.statusCode()).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
    assertThat(count("messages", chat.id())).isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from conversation_members where user_id = ?",
                Long.class,
                other.id()))
        .isZero();
  }

  @Test
  void aTenMegabyteBodyDoesNotHarmTheNextRequest() {
    var chat = chat();
    String body =
        "{\"clientMessageId\":\""
            + UUID.randomUUID()
            + "\",\"text\":\""
            + "x".repeat(10 * 1024 * 1024)
            + "\"}";

    try {
      var response = send("POST", BASE + "/" + chat.id() + "/messages", chat.a().token(), body);
      assertThat(response.statusCode()).isEqualTo(400);
    } catch (IllegalStateException e) {
      // Server có thể ngắt kết nối khi chưa đọc hết thân.
      assertThat(e).hasCauseInstanceOf(java.io.IOException.class);
    }

    assertThat(post(chat.a(), chat.id(), "vẫn chạy").statusCode()).isEqualTo(201);
  }

  @Test
  void bothSidesOpeningAtOnceGetOneConversation() throws Exception {
    for (int round = 0; round < 50; round++) {
      var pair = friends();
      List<Callable<HttpResponse<String>>> calls =
          List.of(
              () -> open(pair.a(), pair.b().id()), () -> open(pair.b(), pair.a().id()));

      var answers = together(calls);

      assertThat(answers).as("vòng " + round).allSatisfy(it -> assertThat(it.statusCode()).isEqualTo(200));
      String id = body(answers.get(0)).path("id").asString();
      assertThat(body(answers.get(1)).path("id").asString()).isEqualTo(id);
      assertThat(count("conversation_members", id)).isEqualTo(2);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from conversation_members where user_id = ?",
                  Long.class,
                  pair.a().id()))
          .isEqualTo(1);
    }
  }

  @Test
  void anExistingConversationOpensWhateverTheRelationshipIsNow() {
    var chat = chat();
    USERS.block(chat.a().id(), chat.b().id());
    redis.delete(messageableKey(chat.a(), chat.b()));

    var mine = body(open(chat.a(), chat.b().id()));
    var theirs = body(view(chat.b(), chat.id()));

    assertThat(mine.path("id").asString()).isEqualTo(chat.id());
    assertThat(mine.path("canSend").asBoolean()).isFalse();
    assertThat(mine.path("blockedByMe").asBoolean()).isTrue();
    assertThat(theirs.path("canSend").asBoolean()).isFalse();
    assertThat(theirs.path("blockedByMe").asBoolean()).isFalse();
  }

  @Test
  void conversationsStayReadableWithoutUserService() {
    var chat = chat();
    post(chat.a(), chat.id(), "xin chào");
    redis.delete(messageableKey(chat.a(), chat.b()));
    redis.delete("community:user-summary:" + chat.a().id());
    redis.delete("community:user-summary:" + chat.b().id());
    USERS.down = true;

    var conversation = view(chat.b(), chat.id());
    var page = read(chat.b(), chat.id(), "");
    var reopened = open(chat.a(), chat.b().id());

    assertThat(conversation.statusCode()).isEqualTo(200);
    assertThat(body(conversation).path("canSend").asBoolean()).isTrue();
    assertThat(body(conversation).path("members"))
        .allSatisfy(
            it -> {
              assertThat(it.path("displayName").isNull()).isTrue();
              assertThat(it.path("username").isNull()).isTrue();
              assertThat(it.path("avatar").path("url128").isNull()).isTrue();
            });
    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(body(page).path("people").get(0).path("userId").asString())
        .isEqualTo(chat.a().id().toString());
    assertThat(body(page).path("people").get(0).path("displayName").isNull()).isTrue();
    assertThat(reopened.statusCode()).isEqualTo(200);

    // Không nhớ việc hỏi hỏng: user-service về thì tên về ngay.
    USERS.down = false;
    assertThat(body(view(chat.b(), chat.id())).path("members").get(0).path("displayName").isNull())
        .isFalse();
  }

  /** Hỏi Messageable rồi hỏi tên, mỗi bước chờ tối đa 2 giây: vẫn trả 200. */
  @Test
  void aHangingUserServiceDelaysButDoesNotBreakReading() {
    var chat = chat();
    redis.delete(messageableKey(chat.a(), chat.b()));
    redis.delete("community:user-summary:" + chat.a().id());
    redis.delete("community:user-summary:" + chat.b().id());
    USERS.delayMillis = 6000;
    long started = System.nanoTime();

    var conversation = view(chat.a(), chat.id());

    System.out.println("GET /{id} khi user-service treo: " + since(started));
    assertThat(conversation.statusCode()).isEqualTo(200);
    assertThat(since(started)).isLessThan(java.time.Duration.ofSeconds(5));
  }

  @Test
  void namesAreCachedUnderThisServicesOwnKeys() {
    var chat = chat();
    view(chat.a(), chat.id());
    int calls = USERS.summaryCalls.get();

    view(chat.a(), chat.id());

    assertThat(USERS.summaryCalls.get()).isEqualTo(calls);
    String key = "community:user-summary:" + chat.a().id();
    assertThat(redis.getExpire(key)).isBetween(1L, 60L);
    assertThat(redis.hasKey("user-summary:" + chat.a().id())).isFalse();
  }
}
