package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

/** TC-041 phần bình luận: 30 trong 60 giây. */
class CommentQuotaIntegrationTest extends CommentTestSupport {

  /** Đặt sẵn {@code taken} lượt đã dùng, đúng khoá mà service đếm. */
  private void used(Member me, int taken) {
    var key = "community:comment-quota:" + me.id();
    for (int i = 0; i < taken; i++) {
      redis.opsForZSet().add(key, "truoc-" + i, CLOCK.instant().toEpochMilli());
    }
    redis.expire(key, Duration.ofSeconds(60));
  }

  @Test
  void ofTenAtOnceOnlyTheFiveThatFitGetThrough() throws Exception {
    var a = named("An");
    var post = openPost(a);
    for (int round = 0; round < 50; round++) {
      var me = named("Bình");
      used(me, 25);

      var responses =
          together(
              Collections.<Callable<HttpResponse<String>>>nCopies(
                  10, () -> comment(me, post, "x")));

      assertThat(responses).filteredOn(it -> it.statusCode() == 201).hasSize(5);
      var refused = responses.stream().filter(it -> it.statusCode() == 429).toList();
      assertThat(refused).hasSize(5);
      assertThat(code(refused.getFirst())).isEqualTo("COMMENT_LIMIT");
      assertThat(Instant.parse(body(refused.getFirst()).path("retryAt").asString()))
          .isBetween(CLOCK.instant(), CLOCK.instant().plusSeconds(60));
    }
  }

  @Test
  void theThirtyFirstWaitsTheMinuteOutAndRepeatsAreFree() {
    var a = named("An");
    var post = openPost(a);
    var clientId = UUID.randomUUID();
    assertThat(comment(a, post, clientId, null, "đầu").statusCode()).isEqualTo(201);
    for (int i = 0; i < 29; i++) {
      assertThat(comment(a, post, "x").statusCode()).isEqualTo(201);
    }

    assertThat(comment(a, post, clientId, null, "đầu").statusCode()).isEqualTo(200);
    assertThat(comment(a, post, "31").statusCode()).isEqualTo(429);
    CLOCK.advance(Duration.ofSeconds(61));
    assertThat(comment(a, post, "sau một phút").statusCode()).isEqualTo(201);
    assertThat(rows(post)).isEqualTo(31);
  }

  @Test
  void refusedCommentsCountButUnreadablePostsDoNot() {
    var a = named("An");
    var me = named("Bình");
    var closed = openPost(a);
    var open = openPost(a);
    commenting(a, closed, false);
    used(me, 28);

    for (int i = 0; i < 5; i++) {
      assertThat(comment(me, UUID.randomUUID(), "x").statusCode()).isEqualTo(404);
    }
    assertThat(comment(me, closed, "x").statusCode()).isEqualTo(403);
    assertThat(comment(me, open, "x").statusCode()).isEqualTo(201);
    assertThat(comment(me, open, "x").statusCode()).isEqualTo(429);
  }

  @Test
  void redisDownLetsTheCommentThrough() {
    var a = named("An");
    var post = openPost(a);
    used(a, 30);
    assertThat(comment(a, post, "x").statusCode()).isEqualTo(429);
    redis.delete("community:comment-quota:" + a.id());
    // Khoá sai kiểu thì script lỗi như khi Redis không trả lời được.
    redis.opsForValue().set("community:comment-quota:" + a.id(), "hỏng");

    assertThat(comment(a, post, "x").statusCode()).isEqualTo(201);
    redis.delete("community:comment-quota:" + a.id());
  }
}
