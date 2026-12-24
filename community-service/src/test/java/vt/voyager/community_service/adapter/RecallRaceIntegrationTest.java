package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** TC-017 phần chữ: thu hồi đồng thời với trả lời, thu hồi lần hai và đọc trang. EC-006. */
class RecallRaceIntegrationTest extends ApiTestSupport {
  private static final int ROUNDS = 50;

  @Autowired DataSource dataSource;
  private ChatEvents events;

  @BeforeEach
  void tap() {
    events = new ChatEvents(rabbit);
  }

  @AfterEach
  void untap() {
    events.close();
  }

  private long deadlocks() {
    return jdbc.queryForObject(
        "select deadlocks from pg_stat_database where datname = current_database()", Long.class);
  }

  private Chat withOneMessage() {
    var chat = chat();
    assertThat(post(chat.a(), chat.id(), "bí mật").statusCode()).isEqualTo(201);
    return chat;
  }

  private void awaitOutbox() {
    await(() -> jdbc.queryForObject("select count(*) from outbox_events", Long.class) == 0);
  }

  private static void assertRecalled(JsonNode message) {
    assertThat(message.path("recalled").asBoolean()).isTrue();
    assertThat(message.path("text").asString("?")).isEmpty();
  }

  private static Instant writtenAt(List<JsonNode> events, String type, long seq) {
    var found =
        events.stream()
            .filter(it -> it.path("type").asString().equals(type))
            .filter(it -> it.path("payload").path("seq").asLong() == seq)
            .toList();
    assertThat(found).as(type + " " + seq).hasSize(1);
    // occurredAt là giờ dòng outbox được ghi.
    return Instant.parse(found.getFirst().path("occurredAt").asString());
  }

  @Test
  void recallAndReplyTogetherBothSucceedAndTheQuoteEndsRecalled() throws Exception {
    long deadlocks = deadlocks();
    int oldText = 0;
    for (int round = 0; round < ROUNDS; round++) {
      var chat = withOneMessage();

      // Đường trả lời dài hơn đường thu hồi: lùi lệnh thu hồi 0 đến 27 ms để cả hai thứ tự đều xảy ra.
      long delay = (round % 10) * 3L;

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> {
                    pause(delay);
                    return recall(chat.a(), chat.id(), 1);
                  },
                  () -> reply(chat.b(), chat.id(), "trả lời", 1)));

      assertThat(answers)
          .as("vòng " + round)
          .extracting(HttpResponse::statusCode)
          .containsExactly(204, 201);
      assertRecalled(body(message(chat.b(), chat.id(), 1)));
      assertRecalled(body(message(chat.b(), chat.id(), 2)).path("replyTo"));
      awaitOutbox();
      await(() -> events.of(chat.id()).size() >= 3);
      var seen = events.of(chat.id());
      var changed = writtenAt(seen, "chat.message.changed", 1);
      var created = writtenAt(seen, "chat.message.created", 2);
      // Trả lời còn thấy chữ cũ thì tín hiệu thu hồi phải tới sau nó.
      if (!body(answers.get(1)).path("replyTo").path("recalled").asBoolean()) {
        oldText++;
        assertThat(changed).as("vòng " + round).isAfter(created);
      }
    }
    System.out.println("Trả lời xong trước khi thu hồi: " + oldText + "/" + ROUNDS + " vòng");
    // Không vòng nào trả lời trước thì phép so thứ tự ở trên chưa kiểm gì.
    assertThat(oldText).isPositive();
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void twoRecallsTogetherAnswer204AndAnnounceOnce() throws Exception {
    long deadlocks = deadlocks();
    var chats = new ArrayList<Chat>();
    for (int round = 0; round < ROUNDS; round++) {
      var chat = withOneMessage();
      chats.add(chat);

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> recall(chat.a(), chat.id(), 1), () -> recall(chat.a(), chat.id(), 1)));

      assertThat(answers)
          .as("vòng " + round)
          .extracting(HttpResponse::statusCode)
          .containsExactly(204, 204);
      assertRecalled(body(message(chat.b(), chat.id(), 1)));
    }

    awaitOutbox();
    pause(500);
    for (int round = 0; round < ROUNDS; round++) {
      assertThat(events.of(chats.get(round).id(), "chat.message.changed"))
          .as("vòng " + round)
          .hasSize(1);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void aPageReadDuringARecallIsWhollyOldOrWhollyRecalled() throws Exception {
    long deadlocks = deadlocks();
    var chats = new ArrayList<Chat>();
    for (int round = 0; round < ROUNDS; round++) {
      var chat = withOneMessage();
      reply(chat.b(), chat.id(), "trả lời", 1);
      chats.add(chat);

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> recall(chat.a(), chat.id(), 1), () -> read(chat.b(), chat.id(), "")));

      assertThat(answers)
          .as("vòng " + round)
          .extracting(HttpResponse::statusCode)
          .containsExactly(204, 200);
      var items = body(answers.get(1)).path("items");
      boolean recalled = items.get(0).path("recalled").asBoolean();
      var expected = recalled ? "" : "bí mật";
      assertThat(items.get(0).path("text").asString("?")).isEqualTo(expected);
      // Một câu lệnh nên trích dẫn khớp với tin gốc trong cùng trang.
      assertThat(items.get(1).path("replyTo").path("recalled").asBoolean()).isEqualTo(recalled);
      assertThat(items.get(1).path("replyTo").path("text").asString("?")).isEqualTo(expected);
      assertRecalled(body(message(chat.b(), chat.id(), 1)));
    }
    awaitOutbox();
    pause(500);
    for (var chat : chats) {
      assertThat(events.of(chat.id(), "chat.message.changed")).hasSize(1);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  // Hai ca dưới không nhờ may rủi: giữ khoá cuộc trò chuyện, cho yêu cầu chờ, rồi mới thu hồi
  // bằng chính kết nối giữ khoá. Yêu cầu đọc trước khi có khoá sẽ thấy trạng thái cũ.

  private HttpResponse<String> whileRecalling(Chat chat, Callable<HttpResponse<String>> request)
      throws Exception {
    try (Connection holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      try (var lock =
          holder.prepareStatement("select 1 from conversations where id = ?::uuid for update")) {
        lock.setString(1, chat.id());
        lock.executeQuery();
      }
      var answer =
          CompletableFuture.supplyAsync(
              () -> {
                try {
                  return request.call();
                } catch (Exception e) {
                  throw new IllegalStateException(e);
                }
              });
      await(
          () ->
              jdbc.queryForObject(
                      "select count(*) from pg_stat_activity where wait_event_type = 'Lock'",
                      Long.class)
                  > 0);
      try (var update =
          holder.prepareStatement(
              "update messages set body = '', recalled_at = now()"
                  + " where conversation_id = ?::uuid and seq = 1")) {
        update.setString(1, chat.id());
        update.executeUpdate();
      }
      holder.commit();
      return answer.get(10, TimeUnit.SECONDS);
    }
  }

  @Test
  void aReplyWaitingForARecallQuotesItAsRecalled() throws Exception {
    var chat = withOneMessage();

    var answer = whileRecalling(chat, () -> reply(chat.b(), chat.id(), "trả lời", 1));

    assertThat(answer.statusCode()).isEqualTo(201);
    assertRecalled(body(answer).path("replyTo"));
  }

  @Test
  void aRecallWaitingForAnotherRecallAnnouncesNothing() throws Exception {
    var chat = withOneMessage();

    var answer = whileRecalling(chat, () -> recall(chat.a(), chat.id(), 1));

    assertThat(answer.statusCode()).isEqualTo(204);
    awaitOutbox();
    pause(500);
    assertThat(events.of(chat.id(), "chat.message.changed")).isEmpty();
  }
}
