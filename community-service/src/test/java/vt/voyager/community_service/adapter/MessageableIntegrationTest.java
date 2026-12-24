package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** TC-006, EC-003: không còn nhắn được thì bị từ chối đúng hạn. */
class MessageableIntegrationTest extends ApiTestSupport {

  private Chat talking() {
    var chat = chat();
    assertThat(post(chat.b(), chat.id(), "đang nhắn").statusCode()).isEqualTo(201);
    assertThat(redis.hasKey(messageableKey(chat.a(), chat.b()))).isTrue();
    return chat;
  }

  private Duration untilRefused(Chat chat) {
    long started = System.nanoTime();
    while (true) {
      var response = post(chat.b(), chat.id(), "còn gửi được không");
      if (response.statusCode() == 403) {
        assertThat(code(response)).isEqualTo("NOT_MESSAGEABLE");
        return since(started);
      }
      assertThat(response.statusCode()).isEqualTo(201);
      assertThat(since(started)).isLessThan(Duration.ofSeconds(5));
      pause(100);
    }
  }

  @Test
  void onlyAllowedIsCachedForAtMost55Seconds() {
    var chat = talking();
    int asked = USERS.messageableCalls.get();

    post(chat.a(), chat.id(), "không hỏi lại");
    view(chat.a(), chat.id());

    assertThat(USERS.messageableCalls.get()).isEqualTo(asked);
    assertThat(redis.getExpire(messageableKey(chat.a(), chat.b()), TimeUnit.MILLISECONDS))
        .isBetween(1L, 55_000L);

    // Dùng lại câu trả lời không được gia hạn nó.
    redis.expire(messageableKey(chat.a(), chat.b()), Duration.ofSeconds(5));
    assertThat(post(chat.a(), chat.id(), "lại gửi").statusCode()).isEqualTo(201);
    assertThat(view(chat.a(), chat.id()).statusCode()).isEqualTo(200);
    assertThat(redis.getExpire(messageableKey(chat.a(), chat.b()), TimeUnit.MILLISECONDS))
        .isBetween(1L, 5_000L);
  }

  @Test
  void blockingAndUnfriendingEventsTakeEffectWithinTwoSeconds() {
    var delays = new ArrayList<Duration>();
    var bodies = new ArrayList<String>();
    for (int round = 0; round < 20; round++) {
      var chat = talking();
      if (round % 2 == 0) {
        USERS.block(chat.a().id(), chat.b().id());
        publishBlocked(chat.a(), chat.b());
      } else {
        USERS.unfriend(chat.a().id(), chat.b().id());
        publishRemoved(chat.a(), chat.b());
      }
      delays.add(untilRefused(chat));
      var refused = body(post(chat.b(), chat.id(), "vẫn không"));
      bodies.add(refused.path("title").asString() + refused.path("detail").asString());
    }
    Collections.sort(delays);
    System.out.println("TC-006 từ lúc phát event tới 403 đầu tiên: p95 " + delays.get(18));

    assertThat(delays.get(18)).isLessThanOrEqualTo(Duration.ofSeconds(2));
    assertThat(bodies.stream().distinct()).hasSize(1);
  }

  @Test
  void theSameEventRepeatedIsHarmlessAndOldMessagesStayReadable() {
    // Test khác trong context chung có thể đã để message trong DLQ.
    rabbit.execute(channel -> channel.queuePurge("community.social.q.dlq"));
    var chat = talking();
    USERS.block(chat.a().id(), chat.b().id());
    for (int i = 0; i < 3; i++) {
      publishBlocked(chat.a(), chat.b());
    }
    untilRefused(chat);

    assertThat(seqs(body(read(chat.b(), chat.id(), ""))).getFirst()).isEqualTo(1);
    assertThat(body(view(chat.a(), chat.id())).path("blockedByMe").asBoolean()).isTrue();
    var theirs = body(view(chat.b(), chat.id()));
    assertThat(theirs.path("blockedByMe").asBoolean()).isFalse();
    assertThat(theirs.path("canSend").asBoolean()).isFalse();
    await(() -> ready("community.social.q") == 0);
    assertThat(ready("community.social.q.dlq")).isZero();
  }

  @Test
  void aLockedAccountIsRefusedOnceTheCachedAnswerExpires() {
    var chat = talking();
    USERS.lock(chat.a().id());

    assertThat(redis.getExpire(messageableKey(chat.a(), chat.b()), TimeUnit.MILLISECONDS))
        .isBetween(1L, 55_000L);
    // Xoá khoá thay cho việc chờ hết hạn.
    redis.delete(messageableKey(chat.a(), chat.b()));

    var refused = post(chat.b(), chat.id(), "tới người bị khoá");
    assertThat(refused.statusCode()).isEqualTo(403);
    assertThat(code(refused)).isEqualTo("NOT_MESSAGEABLE");
  }

  @Test
  void anAllowedAnswerWrittenAfterTheBlockLivesAtMost55Seconds() throws Exception {
    var chat = chat();
    redis.delete(messageableKey(chat.a(), chat.b()));
    var gate = USERS.hold(chat.b().id());
    var sending = CompletableFuture.supplyAsync(() -> post(chat.b(), chat.id(), "đang hỏi"));
    assertThat(gate.asked().await(5, TimeUnit.SECONDS)).isTrue();

    USERS.block(chat.a().id(), chat.b().id());
    publishBlocked(chat.a(), chat.b());
    pause(500);
    gate.release().countDown();

    assertThat(sending.get().statusCode()).isEqualTo(201);
    assertThat(redis.getExpire(messageableKey(chat.a(), chat.b()), TimeUnit.MILLISECONDS))
        .isBetween(1L, 55_000L);
    redis.delete(messageableKey(chat.a(), chat.b()));
    assertThat(post(chat.b(), chat.id(), "sau 55 giây").statusCode()).isEqualTo(403);
  }

  @Test
  void refusalsAreNeverCachedSoFriendsAgainCanSendAtOnce() {
    var chat = talking();
    USERS.unfriend(chat.a().id(), chat.b().id());
    publishRemoved(chat.a(), chat.b());
    untilRefused(chat);
    int asked = USERS.messageableCalls.get();

    post(chat.b(), chat.id(), "vẫn bị");
    post(chat.b(), chat.id(), "vẫn bị");

    assertThat(USERS.messageableCalls.get()).isEqualTo(asked + 2);
    assertThat(redis.hasKey(messageableKey(chat.a(), chat.b()))).isFalse();
    USERS.befriend(chat.a().id(), chat.b().id());
    assertThat(post(chat.b(), chat.id(), "lại là bạn").statusCode()).isEqualTo(201);
  }

  @Test
  void userServiceDownOrHangingGives503WithinThreeSecondsWhenNothingIsCached() {
    var chat = chat();
    redis.delete(messageableKey(chat.a(), chat.b()));
    var other = member();
    USERS.befriend(chat.a().id(), other.id());

    USERS.down = true;
    assertUnavailable(() -> post(chat.a(), chat.id(), "không hỏi được"));
    assertUnavailable(() -> open(chat.a(), other.id()));

    USERS.down = false;
    USERS.delayMillis = 6000;
    assertUnavailable(() -> post(chat.a(), chat.id(), "treo"));
    assertUnavailable(() -> open(chat.a(), other.id()));
    assertThat(count("messages", chat.id())).isZero();
  }

  @Test
  void manyCallersBehindAHangingUserServiceAllGiveUpWithinThreeSeconds() throws Exception {
    var chats = IntStream.range(0, 24).mapToObj(i -> chat()).toList();
    chats.forEach(it -> redis.delete(messageableKey(it.a(), it.b())));
    USERS.delayMillis = 6000;
    List<Callable<HttpResponse<String>>> calls =
        chats.stream()
            .<Callable<HttpResponse<String>>>map(it -> () -> post(it.a(), it.id(), "treo"))
            .toList();
    long started = System.nanoTime();

    var answers = together(calls);

    System.out.println("24 lần gửi khi user-service treo: " + since(started));
    assertThat(since(started)).isLessThan(Duration.ofSeconds(3));
    assertThat(answers).extracting(HttpResponse::statusCode).containsOnly(503);
  }

  private void assertUnavailable(Callable<HttpResponse<String>> call) {
    long started = System.nanoTime();
    HttpResponse<String> response;
    try {
      response = call.call();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    assertThat(since(started)).isLessThan(Duration.ofSeconds(3));
    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(code(response)).isEqualTo("DEPENDENCY_UNAVAILABLE");
  }

  @Test
  void aMalformedEventGoesToTheDeadLetterQueueAndAnUnknownOneIsIgnored() {
    rabbit.execute(channel -> channel.queuePurge("community.social.q.dlq"));
    publish("social.friend.removed", "{\"userA\":\"khong-phai-uuid\"}");
    await(() -> ready("community.social.q.dlq") == 1);

    var chat = talking();
    // Loại lạ nằm đúng hàng này (khai thêm binding sau này) thì bỏ qua, không lỗi.
    rabbit.send(
        "",
        "community.social.q",
        org.springframework.amqp.core.MessageBuilder.withBody(
                ("{\"eventId\":\""
                        + UUID.randomUUID()
                        + "\",\"type\":\"social.la\",\"payload\":{}}")
                    .getBytes())
            .build());
    USERS.unfriend(chat.a().id(), chat.b().id());
    publishRemoved(chat.a(), chat.b());
    untilRefused(chat);
    assertThat(ready("community.social.q.dlq")).isEqualTo(1);
  }

  @Test
  void onlyTheTwoEventsThatEndARelationshipAreTaken() {
    var chat = talking();

    publish(
        "social.friend.accepted",
        "{\"requestId\":\"%s\",\"fromId\":\"%s\",\"toId\":\"%s\"}"
            .formatted(UUID.randomUUID(), chat.a().id(), chat.b().id()));
    pause(500);

    assertThat(redis.hasKey(messageableKey(chat.a(), chat.b()))).isTrue();
  }
}
