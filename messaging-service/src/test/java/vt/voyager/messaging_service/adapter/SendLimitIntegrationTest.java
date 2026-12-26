package vt.voyager.messaging_service.adapter;

import com.mongodb.client.model.Filters;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/** TC-007: 60 lần gửi trong 60 giây bất kỳ. */
class SendLimitIntegrationTest extends ApiTestSupport {

  private record Sender(Member me, List<String> conversations) {}

  private Sender sender(int conversations) {
    var me = member();
    var ids = new ArrayList<String>();
    for (int i = 0; i < conversations; i++) {
      var other = member();
      USERS.befriend(me.id(), other.id());
      ids.add(body(open(me, other.id())).path("id").asString());
    }
    return new Sender(me, ids);
  }

  private long stored(Sender sender) {
    return collection("messages").countDocuments(Filters.eq("senderId", sender.me().id()));
  }

  @Test
  void tenAtOnceAfter55LeaveExactlyFive() throws Exception {
    for (int round = 0; round < 50; round++) {
      var sender = sender(5);
      Instant beforeFirst = CLOCK.instant();
      assertThat(post(sender.me(), sender.conversations().get(0), "1").statusCode())
          .isEqualTo(201);
      Instant afterFirst = CLOCK.instant();
      for (int i = 2; i <= 55; i++) {
        assertThat(post(sender.me(), sender.conversations().get(i % 5), "" + i).statusCode())
            .isEqualTo(201);
      }
      List<Callable<HttpResponse<String>>> calls =
          IntStream.range(0, 10)
              .<Callable<HttpResponse<String>>>mapToObj(
                  i -> () -> post(sender.me(), sender.conversations().get(i % 5), "song song"))
              .toList();

      var answers = together(calls);

      assertThat(answers)
          .as("vòng " + round)
          .extracting(HttpResponse::statusCode)
          .containsExactlyInAnyOrder(201, 201, 201, 201, 201, 429, 429, 429, 429, 429);
      assertThat(stored(sender)).isEqualTo(60);
      for (var refused : answers.stream().filter(it -> it.statusCode() == 429).toList()) {
        assertThat(code(refused)).isEqualTo("MESSAGE_LIMIT");
        assertThat(Instant.parse(body(refused).path("retryAt").asString()))
            .isBetween(beforeFirst.plusMillis(59_999), afterFirst.plusSeconds(60));
      }
    }
  }

  @Test
  void refusedAt59SecondsAllowedAt61AndExactlyAtRetryAt() {
    var sender = sender(1);
    var conversation = sender.conversations().getFirst();
    Instant start = Instant.parse("2026-12-24T08:00:00Z");
    CLOCK.pin(start);
    for (int i = 0; i < 60; i++) {
      assertThat(post(sender.me(), conversation, "tin").statusCode()).isEqualTo(201);
    }

    CLOCK.pin(start.plusSeconds(59));
    var refused = post(sender.me(), conversation, "sớm quá");
    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(body(refused).path("retryAt").asString()).isEqualTo("2026-12-24T08:01:00Z");
    CLOCK.pin(start.plusSeconds(60).minusMillis(1));
    assertThat(post(sender.me(), conversation, "còn 1 ms").statusCode()).isEqualTo(429);
    CLOCK.pin(start.plusSeconds(60));
    assertThat(post(sender.me(), conversation, "đúng mốc").statusCode()).isEqualTo(201);
    CLOCK.pin(start.plusSeconds(61));
    // Lần bị chính giới hạn từ chối không được tính, nên còn đủ 59 chỗ.
    for (int i = 0; i < 59; i++) {
      assertThat(post(sender.me(), conversation, "tiếp").statusCode()).isEqualTo(201);
    }
    assertThat(post(sender.me(), conversation, "quá").statusCode()).isEqualTo(429);
  }

  @Test
  void repeatsAreNotCountedButLaterRefusalsAre() {
    var sender = sender(2);
    var conversation = sender.conversations().getFirst();
    var clientId = UUID.randomUUID();
    post(sender.me(), conversation, clientId, "gốc");
    for (int i = 0; i < 70; i++) {
      assertThat(post(sender.me(), conversation, clientId, "gốc").statusCode()).isEqualTo(200);
    }
    // Lần bị từ chối ở bước sau (không còn là bạn) vẫn tính.
    var other = member();
    USERS.befriend(sender.me().id(), other.id());
    var ended = body(open(sender.me(), other.id())).path("id").asString();
    USERS.unfriend(sender.me().id(), other.id());
    redis.delete(messageableKey(sender.me(), other));
    for (int i = 0; i < 9; i++) {
      assertThat(post(sender.me(), ended, "bị từ chối").statusCode()).isEqualTo(403);
    }
    for (int i = 0; i < 50; i++) {
      assertThat(post(sender.me(), conversation, "tin").statusCode()).isEqualTo(201);
    }

    assertThat(post(sender.me(), conversation, "thứ 61").statusCode()).isEqualTo(429);
    // Gửi lặp tin đã lưu vẫn trả được khi đã đầy.
    assertThat(post(sender.me(), conversation, clientId, "gốc").statusCode()).isEqualTo(200);
    String key = "messaging:send-quota:" + sender.me().id();
    assertThat(redis.getExpire(key)).isBetween(1L, 60L);
    assertThat(stored(sender)).isEqualTo(51);
  }

  @Test
  void theOutsiderOfAConversationDoesNotSpendAnyQuota() {
    var sender = sender(1);

    post(sender.me(), UUID.randomUUID().toString(), "không phải cuộc của mình");

    assertThat(redis.hasKey("messaging:send-quota:" + sender.me().id())).isFalse();
  }

  /** Người đã hết lượt không được biết cuộc của người khác có thật hay không. */
  @Test
  void anExhaustedOutsiderStillGets404ForARealConversation() {
    var sender = sender(1);
    for (int i = 0; i < 60; i++) {
      assertThat(post(sender.me(), sender.conversations().getFirst(), "tin").statusCode())
          .isEqualTo(201);
    }
    var theirs = chat();
    String key = "messaging:send-quota:" + sender.me().id();
    var counted = redis.opsForZSet().rangeWithScores(key, 0, -1);

    var real = post(sender.me(), theirs.id(), "chen vào");
    var unknown = post(sender.me(), UUID.randomUUID().toString(), "chen vào");

    assertThat(real.statusCode()).isEqualTo(404);
    assertThat(unknown.statusCode()).isEqualTo(404);
    var one = (ObjectNode) body(real);
    var other = (ObjectNode) body(unknown);
    one.remove("instance");
    other.remove("instance");
    assertThat(one).isEqualTo(other);
    assertThat(redis.opsForZSet().rangeWithScores(key, 0, -1)).isEqualTo(counted).hasSize(60);
  }
}
