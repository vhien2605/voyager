package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.JsonNode;

/** TC-015: trả lời và trích dẫn; migration V3 trên database đã có tin; đo thời gian. */
class ReplyIntegrationTest extends ApiTestSupport {
  // Biểu tượng cảm xúc là điểm mã thứ 100: cắt theo đơn vị UTF-16 sẽ bẻ đôi nó.
  private static final String LONG = "a".repeat(99) + "😀" + "b".repeat(200);
  private static final String FIRST_100 = "a".repeat(99) + "😀";

  /** 500 tin chèn bằng SQL (API giới hạn 60 tin một phút); tin 3 dài 300 ký tự, của b. */
  private Chat history() {
    var chat = chat();
    for (int i = 1; i <= 500; i++) {
      insert(chat.id(), i, i == 3 ? chat.b() : chat.a(), "TEXT", i == 3 ? LONG : "tin " + i);
    }
    return chat;
  }

  @Test
  void aReplyQuotesTheFirstHundredCodePointsAndLooksTheSameEverywhere() {
    var chat = history();
    var clientId = UUID.randomUUID();

    var created = reply(chat.a(), chat.id(), clientId, "trả lời", "3");

    assertThat(created.statusCode()).isEqualTo(201);
    var message = body(created);
    assertThat(message.path("seq").asLong()).isEqualTo(501);
    assertThat(message.path("recalled").asBoolean(true)).isFalse();
    var quote = message.path("replyTo");
    assertThat(quote.propertyNames())
        .containsExactlyInAnyOrder("seq", "senderId", "text", "recalled", "attachment");
    assertThat(quote.path("seq").asLong()).isEqualTo(3);
    assertThat(quote.path("senderId").asString()).isEqualTo(chat.b().id().toString());
    assertThat(quote.path("text").asString()).isEqualTo(FIRST_100);
    assertThat(quote.path("recalled").asBoolean(true)).isFalse();

    var again = reply(chat.a(), chat.id(), clientId, "trả lời", "3");
    assertThat(again.statusCode()).isEqualTo(200);
    assertThat(body(again)).isEqualTo(message);
    assertThat(body(message(chat.a(), chat.id(), 501))).isEqualTo(message);
    var page = body(read(chat.a(), chat.id(), ""));
    assertThat(page.path("items").get(49)).isEqualTo(message);
    // Tin không trả lời gì có replyTo null.
    var plain = page.path("items").get(0);
    assertThat(plain.has("replyTo") && plain.path("replyTo").isNull()).isTrue();
    assertThat(plain.path("recalled").asBoolean(true)).isFalse();
  }

  @Test
  void aReplyToAReplyQuotesOneLevelOnly() {
    var chat = chat();
    post(chat.a(), chat.id(), "gốc");
    reply(chat.b(), chat.id(), "tầng một", 1);

    var second = body(reply(chat.a(), chat.id(), "tầng hai", 2));

    assertThat(second.path("replyTo").path("text").asString()).isEqualTo("tầng một");
    assertThat(second.path("replyTo").propertyNames())
        .containsExactlyInAnyOrder("seq", "senderId", "text", "recalled", "attachment");
  }

  @Test
  void aWrongReplyToSeqStoresNothingAndLeavesNoHole() {
    var chat = chat();
    post(chat.a(), chat.id(), "một");
    insert(chat.id(), 2, chat.a(), "SYSTEM", "dòng hệ thống");
    // Số 5 chỉ có ở cuộc khác.
    var other = chat();
    for (int i = 1; i <= 5; i++) {
      insert(other.id(), i, other.a(), "TEXT", "tin " + i);
    }

    for (var bad : List.of("0", "-1", "999", "2", "5")) {
      var response = reply(chat.a(), chat.id(), UUID.randomUUID(), "trả lời", bad);
      assertThat(response.statusCode()).as(bad).isEqualTo(400);
      assertThat(code(response)).as(bad).isEqualTo("VALIDATION_FAILED");
      assertThat(body(response).path("field").asString()).as(bad).isEqualTo("replyToSeq");
    }
    for (var wrongType : List.of("\"1\"", "\"một\"", "1.5", "true", "{}", "1e30")) {
      var response = reply(chat.a(), chat.id(), UUID.randomUUID(), "trả lời", wrongType);
      assertThat(response.statusCode()).as(wrongType).isEqualTo(400);
      assertThat(code(response)).as(wrongType).isEqualTo("VALIDATION_FAILED");
    }

    assertThat(count("messages", chat.id())).isEqualTo(2);
    var next = reply(chat.a(), chat.id(), UUID.randomUUID(), "tiếp", "null");
    assertThat(next.statusCode()).isEqualTo(201);
    assertThat(body(next).path("seq").asLong()).isEqualTo(3);
    assertThat(body(next).path("replyTo").isNull()).isTrue();
  }

  @Test
  void aRepeatedSendNeverFailsBecauseOfReplyToSeq() {
    var chat = chat();
    post(chat.a(), chat.id(), "gốc");
    var clientId = UUID.randomUUID();
    var first = body(reply(chat.b(), chat.id(), clientId, "trả lời", "1"));

    for (var other : List.of("999", "0", "null")) {
      var again = reply(chat.b(), chat.id(), clientId, "trả lời", other);
      assertThat(again.statusCode()).as(other).isEqualTo(200);
      assertThat(body(again)).as(other).isEqualTo(first);
    }
  }

  @Test
  void aRecalledOriginalCanStillBeQuoted() {
    var chat = chat();
    post(chat.a(), chat.id(), "sẽ thu hồi");
    assertThat(recall(chat.a(), chat.id(), 1).statusCode()).isEqualTo(204);

    var response = reply(chat.b(), chat.id(), "trả lời", 1);

    assertThat(response.statusCode()).isEqualTo(201);
    var quote = body(response).path("replyTo");
    assertThat(quote.path("text").asString("?")).isEmpty();
    assertThat(quote.path("recalled").asBoolean()).isTrue();
  }

  @Test
  void aPageNamesThePeopleItQuotesFromOutsideThePage() {
    var a = member();
    var b = member();
    var c = member();
    USERS.name(a.id(), "An");
    USERS.name(b.id(), "Bình");
    USERS.name(c.id(), "Chi");
    var group = group(List.of(a, b, c));
    insert(group, 1, c, "TEXT", "từ đầu");
    insert(group, 2, a, "TEXT", "giữa");
    assertThat(reply(b, group, "trả lời Chi", 1).statusCode()).isEqualTo(201);

    var page = body(read(a, group, "?size=1"));

    assertThat(page.path("people").valueStream().map(it -> it.path("displayName").asString()))
        .containsExactlyInAnyOrder("Bình", "Chi");
  }

  @Test
  void theNewColumnsAreAddedToADatabaseThatAlreadyHasMessages() {
    jdbc.execute("create database v2_upgrade");
    var url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/v2_upgrade");
    var source =
        new DriverManagerDataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(source).target("2").load().migrate();
    var old = new JdbcTemplate(source);
    var id = UUID.randomUUID();
    old.update(
        "insert into conversations (id, kind, name, created_at) values (?, 'GROUP', 'n', now())",
        id);
    for (int i = 1; i <= 3; i++) {
      old.update(
          "insert into messages"
              + " (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at)"
              + " values (?, ?, ?, gen_random_uuid(), 'TEXT', 'cũ', now())",
          id,
          i,
          UUID.randomUUID());
    }

    Flyway.configure().dataSource(source).load().migrate();

    assertThat(
            old.queryForObject(
                "select count(*) from messages where body = 'cũ' and reply_to_seq is null"
                    + " and recalled_at is null",
                Long.class))
        .isEqualTo(3);
    // Dòng đã thu hồi không được còn chữ.
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> old.update("update messages set recalled_at = now() where seq = 1"))
        .hasMessageContaining("check constraint");
    old.update("update messages set body = '', recalled_at = now() where seq = 1");
  }

  @Test
  void pagesFullOfQuotesAndRecallsStayQuick() {
    var me = member();
    var other = member();
    var plain = group(List.of(me, other));
    var quoted = group(List.of(me, other));
    for (int i = 1; i <= 200; i++) {
      insert(plain, i, me, "TEXT", "x".repeat(200));
      insert(quoted, i, me, "TEXT", "x".repeat(200));
    }
    jdbc.update(
        "update messages set reply_to_seq = seq - 50 where conversation_id = ?::uuid and seq > 50",
        quoted);
    var first = body(read(me, quoted, ""));
    assertThat(first.path("items").valueStream().map(it -> it.path("replyTo").isNull()))
        .hasSize(50)
        .containsOnly(false);

    for (int i = 0; i < 30; i++) {
      read(me, plain, "");
      read(me, quoted, "");
    }
    measure("trang 50 tin không trích dẫn", () -> read(me, plain, "").statusCode());
    measure("trang 50 tin đều có trích dẫn", () -> read(me, quoted, "").statusCode());
    var seq = new int[1];
    measure("thu hồi", () -> recall(me, quoted, ++seq[0]).statusCode());
  }

  private static void measure(String what, Supplier<Integer> call) {
    var taken = new ArrayList<Duration>();
    for (int i = 0; i < 100; i++) {
      long started = System.nanoTime();
      assertThat(call.get()).isIn(200, 204);
      taken.add(since(started));
    }
    Collections.sort(taken);
    System.out.printf(
        "ĐO %s: p50 %s, p95 %s, max %s%n", what, taken.get(49), taken.get(94), taken.get(99));
    assertThat(taken.get(94)).as(what + ", p95 của NFR-003").isLessThan(Duration.ofSeconds(1));
  }
}
