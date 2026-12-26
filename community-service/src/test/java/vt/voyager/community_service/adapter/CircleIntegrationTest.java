package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.domain.port.CirclePort;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-005: Circle được hỏi, nhớ, xoá và hỏng ra sao. */
class CircleIntegrationTest extends PostTestSupport {

  @Autowired CirclePort circles;

  private static String circleKey(Member member) {
    return "community:circle:" + member.id();
  }

  private static String nameKey(Member member) {
    return "community:user-summary:" + member.id();
  }

  private record Scene(Member author, Member friend, UUID post) {}

  private Scene scene() {
    var a = named("An");
    var b = named("Bình");
    USERS.befriend(a.id(), b.id());
    return new Scene(a, b, stored(a, PostVisibility.FRIENDS));
  }

  @Test
  void aBigCircleIsAskedOnceAndKeptForAtMost55Seconds() {
    var scene = scene();
    var me = scene.friend().id();
    var friends =
        IntStream.range(0, 499).mapToObj(i -> UUID.randomUUID()).toList();
    friends.forEach(it -> USERS.befriend(me, it));
    var followed = IntStream.range(0, 1000).mapToObj(i -> UUID.randomUUID()).toList();
    followed.forEach(it -> USERS.follow(me, it));
    var blocked = IntStream.range(0, 50).mapToObj(i -> UUID.randomUUID()).toList();
    blocked.forEach(it -> USERS.block(me, it));
    int asked = USERS.circleCalls.get();

    for (int i = 0; i < 3; i++) {
      assertThat(view(scene.friend(), scene.post()).statusCode()).isEqualTo(200);
    }
    var circle = circles.of(new UserId(me));

    assertThat(USERS.circleCalls.get()).isEqualTo(asked + 1);
    assertThat(circle.friends()).hasSize(500).contains(new UserId(scene.author().id()));
    assertThat(circle.following()).hasSize(1000).contains(new UserId(followed.getLast()));
    assertThat(circle.blocked()).hasSize(50).contains(new UserId(blocked.getFirst()));
    assertThat(redis.getExpire(circleKey(scene.friend()), TimeUnit.MILLISECONDS))
        .isBetween(50_000L, 55_000L);
    assertThat(redis.getExpire(nameKey(scene.author()))).isBetween(1L, 55L);
    assertThat(USERS.authorizations).last().isEqualTo("Bearer service-token");
  }

  /** Circle lớn hơn nhiều giới hạn 64 KB của JSON mà API này đọc từ ngoài. */
  @Test
  void aCircleOfTenThousandPeopleIsReadWholeFromUserServiceAndFromRedis() {
    var me = named("Nhiều bạn").id();
    var friends = IntStream.range(0, 5000).mapToObj(i -> UUID.randomUUID()).toList();
    friends.forEach(it -> USERS.befriend(me, it));
    var followed = IntStream.range(0, 5000).mapToObj(i -> UUID.randomUUID()).toList();
    followed.forEach(it -> USERS.follow(me, it));
    var blocked = IntStream.range(0, 200).mapToObj(i -> UUID.randomUUID()).toList();
    blocked.forEach(it -> USERS.block(me, it));
    int asked = USERS.circleCalls.get();

    long started = System.nanoTime();
    var first = circles.of(new UserId(me));
    System.out.println("TC-005 Circle 10.200 người từ user-service: " + since(started));
    started = System.nanoTime();
    var again = circles.of(new UserId(me));
    System.out.println("TC-005 Circle 10.200 người từ Redis: " + since(started));

    assertThat(USERS.circleCalls.get()).isEqualTo(asked + 1);
    for (var circle : List.of(first, again)) {
      assertThat(circle.friends()).hasSize(5000).contains(new UserId(friends.getLast()));
      assertThat(circle.following()).hasSize(5000).contains(new UserId(followed.getLast()));
      assertThat(circle.blocked()).hasSize(200).contains(new UserId(blocked.getLast()));
    }
  }

  @Test
  void eachOfTheFourRelationshipEventsForgetsBothPeople() {
    var events =
        List.of(
            new String[] {
              "social.friend.accepted", "{\"requestId\":\"" + UUID.randomUUID() + "\",", "fromId",
              "toId"
            },
            new String[] {"social.friend.removed", "{", "userA", "userB"},
            new String[] {"social.user.followed", "{", "followerId", "followeeId"},
            new String[] {"social.user.blocked", "{", "blockerId", "blockedId"});
    for (var event : events) {
      var one = named("Một");
      var other = named("Hai");
      var bystander = named("Ba");
      for (var it : List.of(one, other, bystander)) {
        circles.of(new UserId(it.id()));
      }

      publish(
          event[0],
          "%s\"%s\":\"%s\",\"%s\":\"%s\"}"
              .formatted(event[1], event[2], one.id(), event[3], other.id()));

      await(
          Duration.ofSeconds(2),
          () -> !redis.hasKey(circleKey(one)) && !redis.hasKey(circleKey(other)));
      assertThat(redis.hasKey(circleKey(bystander))).isTrue();
    }
    assertThat(ready("community.social.q")).isZero();
  }

  @Test
  void blockingTakesEffectWithinTwoSecondsOfItsEvent() {
    var scene = scene();
    assertThat(view(scene.friend(), scene.post()).statusCode()).isEqualTo(200);

    USERS.block(scene.author().id(), scene.friend().id());
    publishBlocked(scene.author(), scene.friend());
    long started = System.nanoTime();

    await(Duration.ofSeconds(2), () -> view(scene.friend(), scene.post()).statusCode() == 404);
    System.out.println("TC-005 chặn tới khi 404: " + since(started));
  }

  @Test
  void anAnswerWrittenAfterTheBlockExpiresWithin55Seconds() throws Exception {
    var scene = scene();
    var gate = USERS.holdCircle(scene.friend().id());
    var reading = CompletableFuture.supplyAsync(() -> view(scene.friend(), scene.post()));
    assertThat(gate.asked().await(5, TimeUnit.SECONDS)).isTrue();

    USERS.block(scene.author().id(), scene.friend().id());
    publishBlocked(scene.author(), scene.friend());
    pause(500);
    gate.release().countDown();

    assertThat(reading.get().statusCode()).isEqualTo(200);
    assertThat(redis.getExpire(circleKey(scene.friend()), TimeUnit.MILLISECONDS))
        .isBetween(1L, 55_000L);
    // Xoá khoá thay cho việc chờ hết hạn.
    redis.delete(circleKey(scene.friend()));
    assertThat(view(scene.friend(), scene.post()).statusCode()).isEqualTo(404);
  }

  private void assertUnavailable(Scene scene) {
    long started = System.nanoTime();
    var response = view(scene.friend(), scene.post());
    var waited = since(started);
    System.out.println("TC-005 user-service hỏng: " + response.statusCode() + " sau " + waited);
    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(code(response)).isEqualTo("DEPENDENCY_UNAVAILABLE");
    assertThat(response.body()).doesNotContain("bài FRIENDS");
    assertThat(waited).isLessThan(Duration.ofSeconds(3));
    assertThat(redis.hasKey(circleKey(scene.friend()))).isFalse();
  }

  @Test
  void anErrorAHangOrAShortAnswerGives503AndNothingIsRemembered() {
    var scene = scene();

    USERS.circleStatus = 500;
    assertUnavailable(scene);
    USERS.recover();

    USERS.circleDelayMillis = 6000;
    assertUnavailable(scene);
    USERS.recover();

    // Thiếu danh sách chặn thì không được coi là không chặn ai.
    USERS.circleBody = "{\"friendIds\":[],\"followingIds\":[]}";
    assertUnavailable(scene);
    USERS.recover();

    assertThat(view(scene.friend(), scene.post()).statusCode()).isEqualTo(200);
  }

  @Test
  void aBrokenOrOldRememberedValueIsAskedAgain() {
    var scene = scene();
    redis.opsForValue().set(circleKey(scene.friend()), "rác");

    assertThat(view(scene.friend(), scene.post()).statusCode()).isEqualTo(200);
  }

  @Test
  void namesThatCannotBeAskedGive503AndNobodyIsTreatedAsLockedWhileTheChatStillWorks() {
    var scene = scene();
    var chat = body(open(scene.friend(), scene.author().id())).path("id").asString();
    assertThat(view(scene.friend(), scene.post()).statusCode()).isEqualTo(200);
    redis.delete(List.of(nameKey(scene.author()), nameKey(scene.friend())));
    USERS.summariesDown = true;
    var unknown = view(scene.friend(), UUID.randomUUID());

    var post = view(scene.friend(), scene.post());

    assertThat(post.statusCode()).isEqualTo(503);
    assertThat(code(post)).isEqualTo("DEPENDENCY_UNAVAILABLE");
    assertThat(post.body()).doesNotContain("bài FRIENDS");
    assertThat(unknown.statusCode()).isEqualTo(404);
    assertThat(redis.hasKey(nameKey(scene.author()))).isFalse();
    var conversation = view(scene.friend(), chat);
    assertThat(conversation.statusCode()).isEqualTo(200);
    assertThat(body(conversation).path("members").get(0).path("displayName").isNull()).isTrue();

    USERS.summariesDown = false;
    assertThat(view(scene.friend(), scene.post()).statusCode()).isEqualTo(200);
  }
}
