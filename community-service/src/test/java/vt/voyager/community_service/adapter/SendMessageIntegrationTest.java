package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** TC-003: gửi song song và gửi lặp. */
class SendMessageIntegrationTest extends ApiTestSupport {
  private static final int ROUNDS = 50;

  @Autowired DataSource dataSource;

  @Test
  void aSentMessageReportsItselfAndMovesTheSendersPointers() {
    var chat = chat();
    var clientId = UUID.randomUUID();

    var response = post(chat.a(), chat.id(), clientId, "chào");

    assertThat(response.statusCode()).isEqualTo(201);
    var message = body(response);
    assertThat(message.path("seq").asLong()).isEqualTo(1);
    assertThat(message.path("senderId").asString()).isEqualTo(chat.a().id().toString());
    assertThat(message.path("kind").asString()).isEqualTo("TEXT");
    assertThat(message.path("text").asString()).isEqualTo("chào");
    assertThat(message.path("clientMessageId").asString()).isEqualTo(clientId.toString());
    assertThat(message.path("sentAt").asString()).endsWith("Z");
    var conversation = body(view(chat.a(), chat.id()));
    assertThat(conversation.path("lastSeq").asLong()).isEqualTo(1);
    conversation
        .path("members")
        .forEach(
            it -> {
              long expected =
                  it.path("userId").asString().equals(chat.a().id().toString()) ? 1 : 0;
              assertThat(it.path("deliveredSeq").asLong()).isEqualTo(expected);
              assertThat(it.path("readSeq").asLong()).isEqualTo(expected);
            });
  }

  @Test
  void tenRequestsWithOneClientMessageIdStoreOneMessage() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var chat = chat();
      var clientId = UUID.randomUUID();
      List<Callable<HttpResponse<String>>> calls =
          IntStream.range(0, 10)
              .<Callable<HttpResponse<String>>>mapToObj(
                  i -> () -> post(chat.a(), chat.id(), clientId, "một lần"))
              .toList();

      var answers = together(calls);

      assertThat(answers)
          .as("vòng " + round)
          .extracting(HttpResponse::statusCode)
          .containsExactlyInAnyOrder(201, 200, 200, 200, 200, 200, 200, 200, 200, 200);
      assertThat(answers).allSatisfy(it -> assertThat(body(it).path("seq").asLong()).isEqualTo(1));
      assertThat(count("messages", chat.id())).isEqualTo(1);
    }
  }

  @Test
  void fiftyMessagesSentTogetherAreNumberedWithoutGaps() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var chat = chat();
      List<Callable<HttpResponse<String>>> calls =
          IntStream.range(0, 50)
              .<Callable<HttpResponse<String>>>mapToObj(
                  i -> () -> post(i % 2 == 0 ? chat.a() : chat.b(), chat.id(), "tin " + i))
              .toList();

      var answers = together(calls);

      assertThat(answers)
          .as("vòng " + round)
          .extracting(HttpResponse::statusCode)
          .containsOnly(201);
      assertThat(
              jdbc.queryForList(
                  "select seq from messages where conversation_id = ?::uuid order by seq",
                  Long.class,
                  chat.id()))
          .containsExactlyElementsOf(LongStream.rangeClosed(1, 50).boxed().toList());
      assertThat(
              jdbc.queryForObject(
                  "select last_seq from conversations where id = ?::uuid", Long.class, chat.id()))
          .isEqualTo(50);
    }
  }

  @Test
  void aStoredMessageSentAgainAfterUnfriendingIsReturnedUnchanged() {
    var chat = chat();
    var clientId = UUID.randomUUID();
    var first = post(chat.a(), chat.id(), clientId, "trước khi huỷ");
    USERS.unfriend(chat.a().id(), chat.b().id());
    redis.delete(messageableKey(chat.a(), chat.b()));

    var again = post(chat.a(), chat.id(), clientId, "trước khi huỷ");

    assertThat(again.statusCode()).isEqualTo(200);
    assertThat(body(again)).isEqualTo(body(first));
    assertThat(count("messages", chat.id())).isEqualTo(1);
    assertThat(post(chat.a(), chat.id(), "tin mới").statusCode()).isEqualTo(403);
  }

  @Test
  void theSameClientMessageIdInTwoConversationsMakesTwoMessages() {
    var first = chat();
    var other = member();
    USERS.befriend(first.a().id(), other.id());
    var second = body(open(first.a(), other.id())).path("id").asString();
    var clientId = UUID.randomUUID();

    var one = post(first.a(), first.id(), clientId, "một");
    var two = post(first.a(), second, clientId, "hai");

    assertThat(List.of(one.statusCode(), two.statusCode())).containsExactly(201, 201);
    assertThat(body(two).path("text").asString()).isEqualTo("hai");
  }

  @Test
  void aLockHeldTooLongGives409AndTheSameRequestWorksLater() throws Exception {
    var chat = chat();
    var clientId = UUID.randomUUID();
    HttpResponse<String> blocked;
    Duration waited;
    try (Connection holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      try (var lock =
          holder.prepareStatement("select 1 from conversations where id = ?::uuid for update")) {
        lock.setString(1, chat.id());
        lock.executeQuery();
        long started = System.nanoTime();
        blocked = post(chat.a(), chat.id(), clientId, "chờ");
        waited = since(started);
      }
      holder.rollback();
    }

    assertThat(blocked.statusCode()).isEqualTo(409);
    assertThat(code(blocked)).isEqualTo("CONFLICT");
    assertThat(waited).isBetween(Duration.ofMillis(1900), Duration.ofSeconds(4));
    assertThat(post(chat.a(), chat.id(), clientId, "chờ").statusCode()).isEqualTo(201);
  }
}
