package vt.voyager.messaging_service.adapter;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import java.util.Date;
import java.net.http.HttpResponse;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import static org.assertj.core.api.Assertions.assertThat;
import tools.jackson.databind.JsonNode;

/** TC-030: tìm trong tin nhắn của chính mình. */
@ExtendWith(OutputCaptureExtension.class)
class MessageSearchIntegrationTest extends GroupTestSupport {

  private HttpResponse<String> search(Member me, Object q, String conversation, String cursor) {
    var body = new LinkedHashMap<String, Object>();
    body.put("q", q);
    if (conversation != null) {
      body.put("conversationId", conversation);
    }
    if (cursor != null) {
      body.put("cursor", cursor);
    }
    return send("POST", BASE + "/search", me.token(), json.writeValueAsString(body));
  }

  private JsonNode found(Member me, String q) {
    return found(me, q, null, null);
  }

  private JsonNode found(Member me, String q, String conversation, String cursor) {
    var response = search(me, q, conversation, cursor);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response);
  }

  private static List<String> snippets(JsonNode answer) {
    var values = new ArrayList<String>();
    answer.path("messages").forEach(it -> values.add(it.path("snippet").asString()));
    return values;
  }

  private static List<String> conversationIds(JsonNode answer) {
    var values = new ArrayList<String>();
    answer.path("conversations").forEach(it -> values.add(it.path("id").asString()));
    return values;
  }

  private String sent(Member me, String conversation, String text) {
    var response = post(me, conversation, text);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return text;
  }

  @Test
  void caseAndMarksAreIgnoredAndAHitSaysWhereAndWho() {
    var chat = chat();
    sent(chat.a(), chat.id(), "Mai đi Đà Nẵng");
    sent(chat.b(), chat.id(), Normalizer.normalize("Đà Nẵng mưa", Normalizer.Form.NFD));

    for (var q : List.of("da nang", "ĐÀ NẴNG", "nan", "  Da Nang  ")) {
      assertThat(snippets(found(chat.a(), q))).as(q).hasSize(2).last().isEqualTo("Mai đi Đà Nẵng");
    }
    var answer = found(chat.a(), "mai di");
    var hit = answer.path("messages").get(0);
    assertThat(hit.path("seq").asLong()).isEqualTo(1);
    assertThat(hit.path("senderId").asString()).isEqualTo(chat.a().id().toString());
    assertThat(hit.path("sentAt").asString()).isNotEmpty();
    var conversation = hit.path("conversation");
    assertThat(conversation.path("id").asString()).isEqualTo(chat.id());
    assertThat(conversation.path("kind").asString()).isEqualTo("DIRECT");
    assertThat(conversation.path("name").isNull()).isTrue();
    assertThat(conversation.path("peer").path("displayName").asString()).isEqualTo("Bình");
    assertThat(conversation.path("faces").isArray()).isTrue();
    assertThat(answer.path("people")).hasSize(1);
    assertThat(answer.path("people").get(0).path("displayName").asString()).isEqualTo("An");
    assertThat(answer.path("nextCursor").isNull()).isTrue();
  }

  @Test
  void percentUnderscoreAndBackslashAreOrdinaryCharacters() {
    var chat = chat();
    for (var text : List.of("giảm 50% nhé", "giảm 500k", "a_b", "axb", "a\\b", "ab")) {
      sent(chat.a(), chat.id(), text);
    }

    assertThat(snippets(found(chat.a(), "50%"))).containsExactly("giảm 50% nhé");
    assertThat(snippets(found(chat.a(), "a_b"))).containsExactly("a_b");
    assertThat(snippets(found(chat.a(), "a\\b"))).containsExactly("a\\b");
    assertThat(snippets(found(chat.a(), "%%"))).isEmpty();
  }

  @Test
  void wrongInputIsRefusedWithTheFieldAlsoForSomebodyElsesConversation() {
    var chat = chat();
    var outsider = member();

    for (var q : new Object[] {null, "đ", " a ", "%", "da\u0000", "x".repeat(101)}) {
      var response = search(chat.a(), q, null, null);
      assertThat(response.statusCode()).as("%s: %s", q, response.body()).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
      assertThat(body(response).path("field").asString()).isEqualTo("q");
      assertThat(search(outsider, q, chat.id(), null).statusCode()).isEqualTo(400);
    }
    // Nửa surrogate phải gửi dạng escape: mã hoá UTF-8 của Java đổi nó thành "?".
    var half =
        send("POST", BASE + "/search", chat.a().token(), "{\"q\":\"a\\ud800b\"}");
    assertThat(half.statusCode()).as(half.body()).isEqualTo(400);
    assertThat(code(half)).isEqualTo("VALIDATION_FAILED");
    assertThat(search(chat.a(), "x".repeat(100), null, null).statusCode()).isEqualTo(200);
    for (var cursor : List.of("", "abc", "MTp4OjE", "!!")) {
      var response = search(chat.a(), "da", null, cursor);
      assertThat(response.statusCode()).as(cursor).isEqualTo(400);
      assertThat(body(response).path("field").asString()).isEqualTo("cursor");
    }
  }

  @Test
  void fortyFiveHitsCome20APageNewestFirstAlsoWithTheSameSentAt() {
    var me = member();
    var other = member();
    var groups = List.of(group(List.of(me, other)), group(List.of(me, other)));
    for (var group : groups) {
      // Mỗi giờ gửi có 5 tin ở mỗi cuộc, nên ranh giới trang rơi giữa các tin cùng giờ.
      int count = group.equals(groups.get(0)) ? 23 : 22;
      var messages = new ArrayList<Document>();
      for (int n = 1; n <= count; n++) {
        var at = Instant.parse("2026-12-01T00:00:00Z").plusSeconds((n - 1) / 5);
        messages.add(
            messageDocument(group, n, other.id(), "TEXT", new Document("text", "trùng " + n), at));
      }
      collection("messages").insertMany(messages);
      updateConversation(
          group,
          Updates.combine(
              Updates.set("lastSeq", (long) count),
              Updates.set("lastMessageAt", Date.from(Instant.now()))));
    }
    var expected =
        collection("messages")
            .find(Filters.in("conversationId", groups.stream().map(HttpTestSupport::uuid).toList()))
            .into(new ArrayList<>())
            .stream()
            .map(
                it ->
                    new Row(
                        it.get("conversationId").toString(),
                        number(it, "seq"),
                        it.getDate("sentAt").toInstant(),
                        true))
            .sorted(NEWEST_FIRST)
            .map(it -> it.conversation() + ":" + it.seq())
            .toList();

    var seen = new ArrayList<String>();
    var sizes = new ArrayList<Integer>();
    String cursor = null;
    do {
      var answer = found(me, "trung", null, cursor);
      sizes.add(answer.path("messages").size());
      answer
          .path("messages")
          .forEach(
              it ->
                  seen.add(
                      it.path("conversation").path("id").asString()
                          + ":"
                          + it.path("seq").asLong()));
      cursor = answer.path("nextCursor").isNull() ? null : answer.path("nextCursor").asString();
    } while (cursor != null);

    assertThat(sizes).containsExactly(20, 20, 5);
    assertThat(seen).containsExactlyElementsOf(expected);
  }

  @Test
  void conversationsAreFoundByNameOnlyOnTheFirstPageAndNotInsideOneConversation() {
    var me = member();
    var friend = friendOf(me, "Trần Đức");
    var silent = friendOf(me, "Đức Anh");
    var direct = body(open(me, friend.id())).path("id").asString();
    open(me, silent.id());
    var group = newGroup(me, friend, friendOf(me, "Chi"));
    updateConversation(group, Updates.set("name", "Đi Đức tháng 5"));
    for (int i = 0; i < 21; i++) {
      sent(friend, direct, "hẹn duc " + i);
    }

    var first = found(me, "duc");

    // Cuộc riêng chưa có tin không có; cuộc có tin mới nhất đứng trước.
    assertThat(conversationIds(first)).containsExactly(direct, group);
    var named = first.path("conversations").get(1);
    assertThat(named.path("kind").asString()).isEqualTo("GROUP");
    assertThat(named.path("name").asString()).isEqualTo("Đi Đức tháng 5");
    assertThat(named.path("peer").isNull()).isTrue();
    assertThat(named.path("faces").isArray()).isTrue();
    assertThat(first.path("conversations").get(0).path("peer").path("displayName").asString())
        .isEqualTo("Trần Đức");
    var second = found(me, "duc", null, first.path("nextCursor").asString());
    assertThat(second.path("messages")).hasSize(1);
    assertThat(second.path("conversations")).isEmpty();
    var inside = found(me, "duc", direct, null);
    assertThat(inside.path("conversations")).isEmpty();
    assertThat(inside.path("messages")).hasSize(20);
    // Theo username.
    assertThat(conversationIds(found(me, "u_" + friend.id().toString().substring(0, 8))))
        .containsExactly(direct);
  }

  @Test
  void atMost20ConversationsAreFoundByNameTheLatestFirst() {
    var me = member();
    var ids = new ArrayList<String>();
    for (int i = 0; i < 21; i++) {
      var group = group(List.of(me));
      insert(group, 1, me, "TEXT", "chào");
      var at = Instant.parse("2026-12-01T00:00:00Z").plusSeconds(i);
      updateConversation(group, Updates.set("lastMessageAt", Date.from(at)));
      ids.add(group);
    }

    assertThat(conversationIds(found(me, "nhom")))
        .containsExactlyElementsOf(ids.reversed().subList(0, 20));
  }

  @Test
  void nothingOfOtherPeopleOrOfALeftGroupIsFoundAndAConversationOutsideIs404() {
    var chat = chat();
    var other = chat();
    sent(other.a(), other.id(), "mật khẩu chung");
    var friend = friendOf(chat.a(), "Chi");
    var group = newGroup(chat.a(), chat.b(), friend);
    updateConversation(group, Updates.set("name", "mật khẩu"));
    sent(chat.a(), group, "mật khẩu nhóm");
    sent(chat.a(), chat.id(), "mật khẩu riêng");
    assertThat(leave(chat.b(), group).statusCode()).isEqualTo(204);

    var mine = found(chat.b(), "mat khau");

    assertThat(snippets(mine)).containsExactly("mật khẩu riêng");
    assertThat(mine.path("conversations")).isEmpty();
    var unknown = search(chat.b(), "mat khau", UUID.randomUUID().toString(), null);
    for (var id : List.of(group, other.id())) {
      var response = search(chat.b(), "mat khau", id, null);
      assertThat(response.statusCode()).isEqualTo(404);
      assertThat(code(response)).isEqualTo("NOT_FOUND");
      assertThat(response.body()).isEqualTo(unknown.body());
    }
  }

  @Test
  void recalledMessagesSystemLinesAndFilesWithoutTextAreNeverFound() {
    var me = member();
    var group = newGroup(me, friendOf(me, "Bình"), friendOf(me, "Chi"));
    sent(me, group, "bí kíp một");
    sent(me, group, "bí kíp hai");
    assertThat(recall(me, group, 2).statusCode()).isEqualTo(204);
    updateConversation(group, Updates.set("name", "Bí kíp"));
    collection("messages")
        .updateMany(
            Filters.and(ofConversation(group), Filters.eq("kind", "SYSTEM")),
            Updates.set("content.text", "Bí kíp"));
    insert(group, 4, me, "TEXT", "");

    var answer = found(me, "bi kip");

    assertThat(snippets(answer)).containsExactly("bí kíp hai");
    assertThat(conversationIds(answer)).containsExactly(group);
    // Không còn bản chữ nào của tin đã thu hồi trong database.
    assertThat(
            messages(group).stream()
                .filter(it -> it.get("recalledAt") != null)
                .map(it -> it.get("content", new Document()).get("text", "")))
        .containsExactly("");
  }

  @Test
  void messagesAndGroupNamesAreFoundWhileUserServiceIsDownOrHangs() {
    var me = member();
    var friend = friendOf(me, "Dừa");
    var direct = body(open(me, friend.id())).path("id").asString();
    sent(me, direct, "dừa xiêm");
    var group = group(List.of(me, friend));
    updateConversation(group, Updates.set("name", "Hội dừa"));
    insert(group, 1, friend, "TEXT", "mua dừa");
    redis.delete(redis.keys("messaging:user-summary:*"));
    for (boolean hangs : new boolean[] {false, true}) {
      USERS.down = !hangs;
      USERS.delayMillis = hangs ? 10_000 : 0;
      long started = System.nanoTime();

      var answer = found(me, "dua");

      assertThat(since(started)).isLessThan(Duration.ofSeconds(4));
      assertThat(snippets(answer)).containsExactly("mua dừa", "dừa xiêm");
      assertThat(conversationIds(answer)).containsExactly(group);
      assertThat(answer.path("people").get(0).path("displayName").isNull()).isTrue();
    }
  }

  @Test
  void searchingWritesNothingAndTheWordIsNeitherLoggedNorEchoed(CapturedOutput output) {
    var chat = chat();
    sent(chat.a(), chat.id(), "từ khóa: kỳdiệu");
    var before = pointers(chat.b(), chat.id());
    var events = collection("outbox").countDocuments();

    assertThat(snippets(found(chat.b(), "kỳdiệu"))).hasSize(1);
    var refused =
        List.of(
            search(chat.b(), "kỳdiệu".repeat(20), null, null),
            search(chat.b(), "kỳdiệu", UUID.randomUUID().toString(), null),
            search(chat.b(), "kỳdiệu", null, "kỳdiệu"),
            search(chat.b(), "kỳdiệu", "kỳdiệu", null),
            send("POST", BASE + "/search", chat.b().token(), "{\"q\":\"kỳdiệu\","),
            send("POST", BASE + "/search", chat.b().token(), "{\"q\":[\"kỳdiệu\"]}"));

    for (var response : refused) {
      assertThat(response.statusCode()).isBetween(400, 404);
      assertThat(response.body()).doesNotContain("kỳdiệu", "kydieu");
    }
    assertThat(output.getAll()).doesNotContain("kỳdiệu", "kydieu");
    assertThat(pointers(chat.b(), chat.id())).isEqualTo(before);
    // Vòng phát của context khác có thể vừa dọn bớt event cũ.
    assertThat(collection("outbox").countDocuments())
        .isLessThanOrEqualTo(events);
  }

  @Test
  void aFoundGroupCarriesItsFirstTwoFacesAndTheirNamesComeWithTheSenders() {
    var me = member();
    var binh = friendOf(me, "Bình");
    var chi = friendOf(me, "Chi");
    var dung = friendOf(me, "Dung");
    var group = newGroup(me, binh, chi, dung);
    var direct = body(open(me, dung.id())).path("id").asString();
    sent(me, direct, "kem riêng");

    // Theo tên nhóm: chưa ai trong faces gửi gì.
    var named = found(me, "da nang");
    assertThat(faces(named.path("conversations").get(0)))
        .containsExactlyElementsOf(names(binh, chi));
    assertThat(people(named)).containsExactlyInAnyOrder("Bình", "Chi");

    var alone = found(me, "kem");
    var hit = alone.path("messages").get(0).path("conversation");
    assertThat(hit.path("faces").isArray()).isTrue();
    assertThat(hit.path("faces")).isEmpty();

    // Theo tin: người gửi vừa là face chỉ có một lần.
    for (int i = 0; i < 20; i++) {
      sent(dung, group, "dừa " + i);
    }
    sent(binh, group, "dừa cuối");
    var first = found(me, "dua");
    var second = found(me, "dua", null, first.path("nextCursor").asString());
    var inside = found(me, "dua", group, null);
    for (var answer : List.of(first, second, inside)) {
      assertThat(faces(answer.path("messages").get(0).path("conversation")))
          .containsExactlyElementsOf(names(binh, chi));
    }
    assertThat(people(first)).containsExactlyInAnyOrder("Bình", "Chi", "Dung");
    assertThat(people(inside)).containsExactlyInAnyOrder("Bình", "Chi", "Dung");
    assertThat(people(second)).containsExactlyInAnyOrder("Bình", "Chi", "Dung");
    var face = named.path("people").get(0);
    assertThat(face.path("username").asString()).startsWith("u_");
    assertThat(face.path("avatar").path("url128").asString()).isNotEmpty();
  }

  /** Một tin đã chèn, để tính kết quả đúng bằng Java. */
  private record Row(String conversation, long seq, Instant sentAt, boolean found) {}

  // MongoDB so uuid theo byte, giống so chuỗi; UUID.compareTo của Java thì không.
  private static final Comparator<Row> NEWEST_FIRST =
      Comparator.comparing(Row::sentAt)
          .thenComparing(Row::conversation)
          .thenComparingLong(Row::seq)
          .reversed();

  @Test
  void pagingThroughManyConversationsGivesEveryMatchOnceNewestFirst() {
    var me = member();
    var other = member();
    var random = new Random(8);
    var base = Instant.parse("2026-12-01T00:00:00Z");
    var rows = new ArrayList<Row>();
    var mine = new ArrayList<String>();
    for (int c = 0; c < 8; c++) {
      boolean own = c < 6;
      var group = group(own ? List.of(me, other) : List.of(other));
      if (own) {
        mine.add(group);
      }
      // Giờ gửi không lùi khi seq tăng; bước 0 hoặc 1 giây nên trùng giờ trong và giữa các cuộc.
      int second = 0;
      int count = c == 0 ? 100 : 40;
      for (int seq = 1; seq <= count; seq++) {
        // Cuộc đầu: 60 tin cuối mới hơn mọi tin khác, nên chiếm liền mấy trang.
        if (c == 0 && seq == 41) {
          second = 1000;
        }
        second += random.nextInt(2);
        boolean recalled = seq % 11 == 0;
        boolean matching = seq % 9 != 0;
        var at = base.plusSeconds(second);
        var content = new Document();
        if (!recalled) {
          content.append("text", (matching ? "trùng " : "khác ") + seq);
        }
        var message = messageDocument(group, seq, other.id(), "TEXT", content, at);
        if (recalled) {
          message.append("recalledAt", Date.from(at));
        }
        collection("messages").insertOne(message);
        rows.add(new Row(group, seq, at, matching && !recalled));
      }
      updateConversation(
          group,
          Updates.combine(
              Updates.set("lastSeq", (long) count),
              Updates.set("lastMessageAt", Date.from(base.plusSeconds(second)))));
    }
    var expected =
        rows.stream()
            .filter(it -> it.found() && mine.contains(it.conversation()))
            .sorted(NEWEST_FIRST)
            .toList();
    assertThat(expected).hasSizeGreaterThanOrEqualTo(150);
    assertThat(expected.subList(0, 45)).allMatch(it -> it.conversation().equals(mine.get(0)));

    assertThat(allHits(me, null)).containsExactlyElementsOf(keys(expected));
    for (var one : List.of(mine.get(0), mine.get(3))) {
      assertThat(allHits(me, one))
          .containsExactlyElementsOf(
              keys(expected.stream().filter(it -> it.conversation().equals(one)).toList()));
    }
  }

  private static List<String> keys(List<Row> rows) {
    return rows.stream().map(it -> it.conversation() + ":" + it.seq()).toList();
  }

  private List<String> allHits(Member me, String conversation) {
    var seen = new ArrayList<String>();
    String cursor = null;
    do {
      var answer = found(me, "trung", conversation, cursor);
      answer
          .path("messages")
          .forEach(
              it ->
                  seen.add(
                      it.path("conversation").path("id").asString()
                          + ":"
                          + it.path("seq").asLong()));
      cursor = answer.path("nextCursor").isNull() ? null : answer.path("nextCursor").asString();
    } while (cursor != null && seen.size() <= 500);
    return seen;
  }

  @Test
  void theNamesAreStillFoundWhileTheIndexIsDownOrHangs(CapturedOutput output) {
    var me = member();
    var friend = friendOf(me, "Trần Đức");
    var direct = body(open(me, friend.id())).path("id").asString();
    sent(me, direct, "hẹn duc");
    assertThat(found(me, "duc").path("messagesUnavailable").asBoolean(true)).isFalse();

    for (boolean hangs : new boolean[] {false, true}) {
      USERS.indexDown = !hangs;
      USERS.indexDelayMillis = hangs ? 10_000 : 0;
      long started = System.nanoTime();

      var answer = found(me, "duc");

      assertThat(since(started)).isLessThan(Duration.ofSeconds(3));
      assertThat(answer.path("messagesUnavailable").asBoolean()).isTrue();
      assertThat(answer.path("messages")).isEmpty();
      assertThat(conversationIds(answer)).containsExactly(direct);
      assertThat(answer.path("nextCursor").isNull()).isTrue();
    }
    assertThat(output.getAll()).doesNotContain("q=duc", "\"query\"");
  }

  @Test
  void whatTheIndexHasNotForgottenYetIsNotShown() {
    var me = member();
    var friend = friendOf(me, "Bình");
    var group = newGroup(me, friend, friendOf(me, "Chi"));
    var direct = body(open(me, friend.id())).path("id").asString();
    sent(me, group, "sót lại trong nhóm");
    sent(me, direct, "sót lại đã thu hồi");
    sent(me, direct, "sót lại còn đây");
    assertThat(snippets(found(friend, "sot lai"))).hasSize(3);

    USERS.freezeIndex();
    assertThat(recall(me, direct, 1).statusCode()).isEqualTo(204);
    assertThat(leave(friend, group).statusCode()).isEqualTo(204);

    assertThat(snippets(found(friend, "sot lai"))).containsExactly("sót lại còn đây");
  }

  @Test
  void pagesWithRecalledMessagesBetweenStillGiveEveryLiveOneOnce() {
    var me = member();
    var group = group(List.of(me));
    for (int seq = 1; seq <= 50; seq++) {
      insert(group, seq, me, "TEXT", "trùng " + seq);
    }
    assertThat(found(me, "trung").path("messages")).hasSize(20);
    USERS.freezeIndex();
    var expected = new ArrayList<String>();
    for (int seq = 50; seq >= 1; seq--) {
      // Cả trang đầu trừ một tin, và rải rác ở các trang sau.
      if (seq > 31 || seq % 7 == 0) {
        assertThat(recall(me, group, seq).statusCode()).isEqualTo(204);
      } else {
        expected.add(group + ":" + seq);
      }
    }

    assertThat(allHits(me, null)).containsExactlyElementsOf(expected);
  }

  private static List<String> faces(JsonNode conversation) {
    return strings(conversation.path("faces"));
  }

  private static List<String> people(JsonNode answer) {
    var values = new ArrayList<String>();
    answer.path("people").forEach(it -> values.add(it.path("displayName").asString()));
    return values;
  }
}
