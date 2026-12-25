package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.notification_service.domain.port.PushPort;
import vt.voyager.notification_service.domain.value.UserId;

/** TC-022 (presence) và TC-028 của M16, phần phía server. */
class PresenceIntegrationTest extends RealtimeTestSupport {
  @Autowired PushPort push;

  private Member an;
  private Member binh;
  private Member chi;

  @BeforeEach
  void friendsPastTheStartupWindow() {
    CLOCK.advance(Duration.ofSeconds(31));
    pause(500);
    an = member("An");
    binh = member("Bình");
    chi = member("Chi");
    USERS.befriend(an.id(), binh.id());
  }

  @AfterEach
  void restore() {
    USERS.friendDelayMillis = 0;
    USERS.down = false;
    CLOCK.reset();
  }

  @Test
  void refusesAnOversizedBodyBeforeReadingItAll() {
    String oversized = "{\"visible\":false,\"x\":\"" + "a".repeat(70 * 1024) + "\"}";

    var response = send("PUT", "/api/presence/me", an.token(), oversized);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("VALIDATION_FAILED");
    assertThat(call("GET", "/api/presence/me", an.token()).body()).contains("\"visible\":true");
    assertThat(send("PUT", "/api/presence/me", an.token(), "{\"visible\":false}").statusCode())
        .isEqualTo(200);
  }

  @Test
  void friendsSeeEachOtherAndAStrangerHearsNothing() {
    var binhTab = ready(binh);
    var chiTab = ready(chi);

    var anTab = ready(an);

    await(() -> binhTab.online().contains(an.id()));
    assertThat(anTab.online()).containsExactly(binh.id());
    assertThat(binhTab.changes()).hasSize(1);
    var first = anTab.snapshots().getFirst();
    assertThat(first.get("v").asInt()).isEqualTo(1);
    assertThat(first.get("data").get("known").asBoolean()).isTrue();
    pause(500);
    assertThat(chiTab.presence).hasSize(1);
    assertThat(chiTab.online()).isEmpty();
    assertThat(USERS.authorizations).containsOnly("Bearer service-token");
  }

  @Test
  void aShortDropTellsNobodyAndThirtyOneSecondsMeansOffline() throws Exception {
    var binhTab = ready(binh);
    var anTab = ready(an);
    await(() -> binhTab.online().contains(an.id()));

    for (int seconds : List.of(5, 29)) {
      leave(an, anTab);
      CLOCK.advance(Duration.ofSeconds(seconds));
      pause(600);
      anTab = ready(an);
      pause(600);
      assertThat(binhTab.changes()).as("rớt %s giây", seconds).hasSize(1);
    }

    leave(an, anTab);
    CLOCK.advance(Duration.ofSeconds(31));
    await(() -> !binhTab.online().contains(an.id()));
    assertThat(binhTab.changes()).hasSize(2);
  }

  @Test
  void closingOneOfTwoTabsChangesNothing() throws Exception {
    var binhTab = ready(binh);
    var one = ready(an);
    var two = ready(an);
    await(() -> binhTab.online().contains(an.id()));

    one.socket.sendClose(1000, "");
    one.closeCode(5);
    CLOCK.advance(Duration.ofSeconds(31));
    pause(800);

    assertThat(binhTab.changes()).hasSize(1);
    assertThat(two.online()).containsExactly(binh.id());
  }

  @Test
  void hidingWorksBothWaysAndShowingBringsItBack() throws Exception {
    var binhTab = ready(binh);
    var anTab = ready(an);
    await(() -> binhTab.online().contains(an.id()));
    assertThat(visible(an)).isTrue();

    assertThat(setVisible(an, false).statusCode()).isEqualTo(200);

    await(() -> binhTab.online().isEmpty() && anTab.online().isEmpty());
    assertThat(anTab.snapshots().getLast().get("data").get("known").asBoolean()).isTrue();
    assertThat(visible(an)).isFalse();

    // Đang tắt: không ai biết gì về ai, kể cả khi ra vào.
    int heard = anTab.presence.size();
    int told = binhTab.changes().size();
    leave(binh, binhTab);
    CLOCK.advance(Duration.ofSeconds(31));
    pause(600);
    var binhAgain = ready(binh);
    pause(600);
    assertThat(anTab.presence).hasSize(heard);
    assertThat(binhAgain.online()).isEmpty();
    assertThat(binhAgain.changes()).isEmpty();
    var anAgain = ready(an);
    assertThat(anAgain.online()).isEmpty();
    pause(400);
    assertThat(binhAgain.changes()).isEmpty();
    assertThat(binhTab.changes()).hasSize(told);

    assertThat(setVisible(an, true).body()).contains("\"visible\":true");

    await(() -> binhAgain.online().contains(an.id()) && anTab.online().contains(binh.id()));
  }

  @Test
  void visibilityDefaultsToTrueAndRejectsAnythingButABoolean() {
    assertThat(visible(chi)).isTrue();
    for (String body : List.of("{}", "{\"visible\":\"yes\"}", "{\"visible\":1}", "{\"visible\":null}", "[]", "x")) {
      assertThat(send("PUT", "/api/presence/me", chi.token(), body).statusCode())
          .as(body)
          .isEqualTo(400);
    }
    assertThat(call("GET", "/api/presence/me", null).statusCode()).isEqualTo(401);
    assertThat(visible(chi)).isTrue();
  }

  @Test
  void concurrentChangesNeverFailAndLeaveOneRow() throws Exception {
    for (int round = 0; round < 20; round++) {
      var user = member("U" + round);
      var puts =
          IntStream.range(0, 10)
              .<Callable<HttpResponse<String>>>mapToObj(i -> () -> setVisible(user, i % 2 == 0))
              .toList();

      assertThat(together(puts)).extracting(HttpResponse::statusCode).containsOnly(200);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from notification_settings where user_id = ?",
                  Integer.class,
                  user.id()))
          .isEqualTo(1);
    }
  }

  @Test
  void unfriendingAndBlockingHideBothSidesWithinFiveSeconds() {
    USERS.befriend(an.id(), chi.id());
    var anTab = ready(an);
    var binhTab = ready(binh);
    var chiTab = ready(chi);
    await(() -> anTab.online().size() == 2);

    USERS.unfriend(an.id(), binh.id());
    var started = Instant.now();
    deliver(removed(an, binh, Instant.now()));
    await(() -> !anTab.online().contains(binh.id()) && binhTab.online().isEmpty());
    USERS.unfriend(an.id(), chi.id());
    deliver(blocked(an, chi, Instant.now()));
    await(() -> anTab.online().isEmpty() && chiTab.online().isEmpty());
    assertThat(Duration.between(started, Instant.now())).isLessThan(Duration.ofSeconds(5));

    // Người vừa hết là bạn ra vào thì bên kia không nghe gì nữa.
    int heard = anTab.presence.size();
    var binhSecond = ready(binh);
    assertThat(binhSecond.online()).isEmpty();
    pause(500);
    assertThat(anTab.presence).hasSize(heard);
  }

  @Test
  void anAcceptedInvitationShowsEachOtherAndARepeatedEventIsHarmless() {
    var anTab = ready(an);
    var chiTab = ready(chi);
    assertThat(anTab.online()).isEmpty();

    USERS.befriend(an.id(), chi.id());
    var accepted = accepted(UUID.randomUUID(), an, chi, Instant.now());
    deliver(accepted);

    await(() -> anTab.online().contains(chi.id()) && chiTab.online().contains(an.id()));
    send(accepted);
    pause(600);
    assertThat(anTab.online()).contains(chi.id());
    assertThat(chiTab.online()).containsExactly(an.id());
  }

  @Test
  void aRevokedOrLockedLastSessionIsOfflineAtOnce() {
    for (boolean locked : List.of(false, true)) {
      String sid = UUID.randomUUID().toString();
      var user = memberIn("Dũng", sid);
      USERS.befriend(binh.id(), user.id());
      deliver(accepted(UUID.randomUUID(), binh, user, Instant.now()));
      var binhTab = ready(binh);
      var tab = ready(user);
      await(() -> binhTab.online().contains(user.id()));

      if (locked) {
        redis
            .opsForValue()
            .set("revoked:user:" + user.id(), Instant.now().toString(), Duration.ofMinutes(1));
      } else {
        redis.opsForValue().set("revoked:sid:" + sid, "1", Duration.ofMinutes(1));
      }

      // Không chỉnh giờ: không được chờ 30 giây.
      await(() -> !binhTab.online().contains(user.id()));
      assertThat(tab.closed).isDone();
      binhTab.socket.abort();
    }
  }

  @Test
  void revokingOneOfTwoSessionsChangesNothing() throws Exception {
    String sid = UUID.randomUUID().toString();
    var phone = memberIn("Dũng", sid);
    var laptop = otherSession(phone, UUID.randomUUID().toString());
    USERS.befriend(binh.id(), phone.id());
    var binhTab = ready(binh);
    var phoneTab = ready(phone);
    ready(laptop);
    await(() -> binhTab.online().contains(phone.id()));

    redis.opsForValue().set("revoked:sid:" + sid, "1", Duration.ofMinutes(1));
    assertThat(phoneTab.closeCode(5)).isEqualTo(4401);
    pause(600);

    assertThat(binhTab.changes()).hasSize(1);
  }

  /** EC-006. */
  @Test
  void anAnswerThatArrivesAfterTheUnfriendingIsNeitherSentNorCached() throws Exception {
    var binhTab = ready(binh);
    var gate = USERS.hold(an.id());
    var anTab = open(an);
    assertThat(gate.asked().await(5, TimeUnit.SECONDS)).isTrue();

    USERS.unfriend(an.id(), binh.id());
    deliver(removed(an, binh, Instant.now()));
    gate.release().countDown();

    await(() -> !anTab.snapshots().isEmpty());
    pause(500);
    assertThat(anTab.online()).isEmpty();
    assertThat(binhTab.online()).isEmpty();
    assertThat(binhTab.changes()).isEmpty();
    var second = ready(an);
    assertThat(second.online()).as("đọc từ cache").isEmpty();
  }

  /** EC-009: lệnh xoá cache hỏng hẳn (giá trị thế hệ sai kiểu nên INCR báo lỗi). */
  @Test
  void aCacheThatCouldNotBeClearedIsNeverUsedAgain() throws Exception {
    redis.opsForValue().set("friends:gen:" + an.id(), "x");
    redis.opsForValue().set("friends:gen:" + binh.id(), "x");
    var binhTab = ready(binh);
    var anTab = ready(an);
    await(() -> binhTab.online().contains(an.id()));
    assertThat(redis.keys("friends:*:x:" + an.id())).hasSize(1);

    USERS.unfriend(an.id(), binh.id());
    deliver(removed(an, binh, Instant.now()));
    await(() -> binhTab.online().isEmpty() && anTab.online().isEmpty());

    assertThat(ready(an).online()).isEmpty();
    assertThat(ready(binh).online()).isEmpty();
  }

  /** TC-022 và EC-009: Redis ngừng thật. */
  @Test
  void unfriendingWhileRedisIsDownStillHolds() throws Exception {
    var binhTab = ready(binh);
    var anTab = ready(an);
    await(() -> binhTab.online().contains(an.id()));

    var docker = REDIS.getDockerClient();
    docker.pauseContainerCmd(REDIS.getContainerId()).exec();
    try {
      USERS.unfriend(an.id(), binh.id());
      deliver(removed(an, binh, Instant.now()));
      // Không kiểm được phiên: đóng mọi kết nối, giao diện coi là không biết.
      assertThat(anTab.closeCode(15)).isEqualTo(4503);
      assertThat(binhTab.closeCode(15)).isEqualTo(4503);
      assertThat(setVisible(chi, false).statusCode()).isEqualTo(200);
      assertThat(visible(chi)).isFalse();
    } finally {
      docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
    }

    assertThat(ready(an).online()).isEmpty();
    assertThat(ready(binh).online()).isEmpty();
  }

  /** TC-022: user-service ngừng. */
  @Test
  void unknownWhileFriendsCannotBeFetchedAndKnownWhenTheyCan() {
    rabbit.execute(channel -> channel.queuePurge("notification.q.dlq"));
    USERS.down = true;
    var binhTab = ready(binh);
    var anTab = ready(an);
    assertThat(anTab.snapshots().getFirst().get("data").get("known").asBoolean()).isFalse();
    assertThat(anTab.online()).isEmpty();
    // Chuông vẫn chạy.
    deliver(requested(UUID.randomUUID(), chi, an, Instant.now()));
    await(() -> !anTab.unreadCounts().isEmpty());

    USERS.down = false;
    CLOCK.advance(Duration.ofSeconds(6));

    await(() -> anTab.online().contains(binh.id()) && binhTab.online().contains(an.id()));
    assertThat(anTab.snapshots().getLast().get("data").get("known").asBoolean()).isTrue();
    assertThat(ready("notification.q.dlq")).isZero();
  }

  @Test
  void nobodyKeepsAskingAboutSomeoneWhoLeftWhileUserServiceWasDown() throws Exception {
    USERS.down = true;
    var tab = ready(chi);
    leave(chi, tab);
    CLOCK.advance(Duration.ofSeconds(31));
    pause(800);
    int calls = USERS.friendCalls.get();

    for (int i = 0; i < 3; i++) {
      CLOCK.advance(Duration.ofSeconds(6));
      pause(500);
    }

    assertThat(USERS.friendCalls.get()).isEqualTo(calls);
  }

  @Test
  void nothingIsKnownDuringTheFirstThirtySeconds() {
    CLOCK.rewindToStartup();
    pause(500);
    var binhTab = ready(binh);
    var anTab = ready(an);
    pause(500);
    assertThat(anTab.snapshots().getFirst().get("data").get("known").asBoolean()).isFalse();
    assertThat(binhTab.changes()).isEmpty();
    assertThat(binhTab.online()).isEmpty();

    CLOCK.advance(Duration.ofSeconds(31));

    await(() -> anTab.online().contains(binh.id()) && binhTab.online().contains(an.id()));
    assertThat(binhTab.snapshots().getLast().get("data").get("known").asBoolean()).isTrue();
  }

  @Test
  void atMostEightQuestionsAboutFriendsAtOnce() {
    USERS.friendDelayMillis = 100;
    USERS.maxInFlight.set(0);

    var tabs = IntStream.range(0, 30).mapToObj(i -> open(member("M" + i))).toList();

    await(() -> tabs.stream().noneMatch(tab -> tab.snapshots().isEmpty()));
    assertThat(USERS.maxInFlight.get()).isBetween(2, 8);
  }

  @Test
  void connectingAndDisconnectingTogetherEndsWithTheTruth() throws Exception {
    var binhTab = ready(binh);
    var current = ready(an);
    await(() -> binhTab.online().contains(an.id()));

    for (int round = 0; round < 50; round++) {
      var leaving = current;
      String ticket = ticket(an);
      var next = new Tab();
      together(
          List.<Callable<Object>>of(
              () -> leaving.socket.sendClose(1000, "").join(),
              () -> next.socket = connect(ticket, WEB, next).join()));
      leaving.closeCode(5);
      await(() -> connections(an) == 1);
      CLOCK.advance(Duration.ofSeconds(31));
      pause(300);
      assertThat(binhTab.online()).as("vòng %s còn một tab", round).containsExactly(an.id());

      // Vòng lẻ: tab cuối vừa mở đã đóng.
      if (round % 2 == 0) {
        current = next;
        continue;
      }
      next.socket.sendClose(1000, "").join();
      next.closeCode(5);
      await(() -> connections(an) == 0);
      pause(100);
      CLOCK.advance(Duration.ofSeconds(31));
      await(() -> binhTab.online().isEmpty());
      current = ready(an);
      await(() -> binhTab.online().contains(an.id()));
    }
  }

  private long connections(Member me) {
    var user = new UserId(me.id());
    return push.connections().stream().filter(it -> it.session().userId().equals(user)).count();
  }

  /** Mở tab và chờ snapshot đầu tiên. */
  private Tab ready(Member me) {
    var tab = open(me);
    await(() -> !tab.snapshots().isEmpty());
    return tab;
  }

  /** Đóng tab cuối và chờ server gỡ xong. */
  private void leave(Member me, Tab tab) throws Exception {
    tab.socket.sendClose(1000, "");
    tab.closeCode(5);
    await(() -> connections(me) == 0);
    pause(100);
  }

  private boolean visible(Member me) {
    var response = call("GET", "/api/presence/me", me.token());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json.readTree(response.body()).get("visible").asBoolean();
  }

  private HttpResponse<String> setVisible(Member me, boolean visible) {
    return send("PUT", "/api/presence/me", me.token(), "{\"visible\":" + visible + "}");
  }

  private static void pause(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }
}
