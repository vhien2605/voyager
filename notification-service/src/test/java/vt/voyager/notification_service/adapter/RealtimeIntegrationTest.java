package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/** TC-020 và TC-021 của M16, phần phía server. */
class RealtimeIntegrationTest extends RealtimeTestSupport {

  @Test
  void aTicketOpensExactlyOneConnection() throws Exception {
    for (int round = 0; round < 50; round++) {
      String ticket = ticket(member("An"));
      Callable<Integer> open = () -> handshake(ticket, WEB);

      assertThat(together(List.of(open, open))).containsExactlyInAnyOrder(101, 401);
    }
  }

  @Test
  void wrongExpiredOrMissingTicketsAndForeignPagesAreRefused() {
    var an = member("An");
    String expired = ticket(an);
    redis.keys("ws-ticket:*").forEach(key -> redis.expire(key, Duration.ofMillis(1)));

    await(() -> redis.keys("ws-ticket:*").isEmpty());
    assertThat(handshake(expired, WEB)).isEqualTo(401);
    assertThat(handshake("khong-co", WEB)).isEqualTo(401);
    assertThat(handshake("", WEB)).isEqualTo(401);
    assertThat(handshake(ticket(an), "http://evil.example")).isEqualTo(403);
    assertThat(call("POST", "/api/notifications/ws-tickets", null).statusCode()).isEqualTo(401);
  }

  @Test
  void redisKeepsOnlyAHashForThirtySeconds() {
    redis.delete(redis.keys("ws-ticket:*"));
    String ticket = ticket(member("An"));

    var keys = redis.keys("ws-ticket:*");
    assertThat(keys).hasSize(1);
    String key = keys.iterator().next();
    assertThat(key).doesNotContain(ticket);
    assertThat(redis.opsForValue().get(key)).doesNotContain(ticket);
    assertThat(redis.getExpire(key)).isBetween(1L, 30L);
  }

  @Test
  void everyTabOfTheRecipientHearsAboutASavedNotification() {
    var an = member("An");
    var binh = member("Bình");
    var tabs = List.of(open(binh), open(binh));
    var stranger = open(member("Chi"));

    deliver(requested(UUID.randomUUID(), an, binh, Instant.now()));

    for (var tab : tabs) {
      await(() -> !tab.unreadCounts().isEmpty());
      assertThat(tab.unreadCounts()).containsExactly(1);
      var created = tab.of("notification.created");
      assertThat(created).hasSize(1);
      assertThat(created.getFirst().get("v").asInt()).isEqualTo(1);
      assertThat(created.getFirst().get("id").asString()).isNotBlank();
      // Cùng hình dạng với một dòng của GET /api/notifications, thêm merged.
      var data = (ObjectNode) created.getFirst().get("data").deepCopy();
      assertThat(data.remove("merged").asBoolean()).isFalse();
      assertThat(data).isEqualTo(items(bell(binh, "")).getFirst());
    }
    assertThat(tabs.get(0).messages.getFirst().get("id"))
        .isEqualTo(tabs.get(1).messages.getFirst().get("id"));
    assertThat(stranger.messages).isEmpty();
    assertThat(stranger.changes()).isEmpty();
  }

  @Test
  void aWithdrawnInvitationIsTakenBack() {
    var an = member("An");
    var binh = member("Bình");
    var request = UUID.randomUUID();
    deliver(requested(request, an, binh, Instant.now()));
    long id = items(bell(binh, "")).getFirst().get("id").asLong();
    var tab = open(binh);

    deliver(closed(request, an, binh, Instant.now()));

    await(() -> !tab.unreadCounts().isEmpty());
    assertThat(tab.of("notification.removed").getFirst().get("data").get("id").asLong())
        .isEqualTo(id);
    assertThat(tab.unreadCounts()).containsExactly(0);
  }

  @Test
  void readingInOneTabUpdatesTheOther() {
    var an = member("An");
    var binh = member("Bình");
    deliver(
        requested(UUID.randomUUID(), an, binh, Instant.now()),
        followed(member("Chi"), binh, Instant.now()));
    var other = open(binh);
    long newest = items(bell(binh, "")).getFirst().get("id").asLong();

    call("PUT", "/api/notifications/" + newest + "/read", binh.token());
    await(() -> other.unreadCounts().equals(List.of(1)));
    send("PUT", "/api/notifications/read-all", binh.token(), "{\"upTo\":" + newest + "}");

    await(() -> other.unreadCounts().equals(List.of(1, 0)));
  }

  @Test
  void theLastNumberIsRightWhenManyEventsArriveTogether() {
    var binh = member("Bình");
    var tab = open(binh);
    var events =
        IntStream.range(0, 40)
            .mapToObj(i -> requested(UUID.randomUUID(), member("M" + i), binh, Instant.now()))
            .toArray(Event[]::new);

    deliver(events);

    await(() -> tab.of("notification.created").size() == 40 && tab.unreadCounts().size() == 40);
    assertThat(tab.unreadCounts().getLast()).isEqualTo(40);
  }

  @Test
  void aHangingUserServiceHoldsNeitherTheConsumerNorABlock() {
    var an = member("An");
    var binh = member("Bình");
    deliver(requested(UUID.randomUUID(), an, binh, Instant.now()));
    long invitation = items(bell(binh, "")).getFirst().get("id").asLong();
    var tab = open(binh);
    var follows =
        IntStream.range(0, 40)
            .mapToObj(i -> followed(member("Fan " + i), binh, Instant.now()))
            .toList();
    USERS.summaryDelayMillis = 30_000;
    int before = processed();
    long started = System.nanoTime();

    follows.forEach(this::send);
    send(blocked(binh, an, Instant.now().plusSeconds(1)));

    await(() -> processed() == before + 41 && ready("notification.q") == 0);
    await(
        () ->
            tab.of("notification.removed").stream()
                    .anyMatch(it -> it.get("data").get("id").asLong() == invitation)
                && !tab.unreadCounts().isEmpty()
                && tab.unreadCounts().getLast() == 1);
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
  }

  @Test
  void anInvitationWithdrawnWhileItsNameIsFetchedIsNotAnnounced() throws Exception {
    var binh = member("Bình");
    var an = member("An");
    var request = UUID.randomUUID();
    var tab = open(binh);
    USERS.summaryDelayMillis = 1500;
    int calls = USERS.calls.get();
    send(requested(request, an, binh, Instant.now()));
    await(() -> USERS.calls.get() > calls);

    send(closed(request, an, binh, Instant.now()));

    await(() -> !tab.unreadCounts().isEmpty() && tab.unreadCounts().getLast() == 0);
    Thread.sleep(2000);
    var types = tab.messages.stream().map(it -> it.get("type").asString()).toList();
    assertThat(types).contains("notification.removed");
    assertThat(types.subList(types.indexOf("notification.removed"), types.size()))
        .doesNotContain("notification.created");
    assertThat(tab.unreadCounts().getLast()).isZero();
  }

  @Test
  void theLastPushedNumberMatchesTheDatabaseAfterConcurrentChanges() throws Exception {
    var binh = member("Bình");
    var tab = open(binh);
    var an = member("An");
    for (int round = 0; round < 50; round++) {
      var request = UUID.randomUUID();
      var invitation = requested(request, member("M" + round), binh, Instant.now());
      var follow = followed(member("F" + round), binh, Instant.now());
      var other = requested(UUID.randomUUID(), an, binh, Instant.now());
      int before = processed();

      together(
          List.<Callable<Object>>of(
              () -> {
                send(invitation);
                send(other);
                return null;
              },
              () -> {
                send(follow);
                return null;
              },
              () -> send("PUT", "/api/notifications/read-all", binh.token(), "{\"upTo\":999999}")));

      await(() -> processed() == before + 3);
      await(
          () ->
              !tab.unreadCounts().isEmpty() && tab.unreadCounts().getLast() == unread(binh));
      Thread.sleep(50);
      assertThat(tab.unreadCounts().getLast()).as("vòng " + round).isEqualTo(unread(binh));
    }
  }

  @Test
  void theHandshakeAnswers503WhenRedisIsDown() {
    String ticket = ticket(member("Bình"));
    var docker = REDIS.getDockerClient();
    docker.pauseContainerCmd(REDIS.getContainerId()).exec();
    try {
      assertThat(handshake(ticket, WEB)).isEqualTo(503);
    } finally {
      docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
    }
  }

  @Test
  void loggingOutClosesOnlyThatSessionWithinFiveSeconds() throws Exception {
    String sid = UUID.randomUUID().toString();
    var phone = memberIn("Bình", sid);
    var laptop = otherSession(phone, UUID.randomUUID().toString());
    var phoneTab = open(phone);
    var laptopTab = open(laptop);

    redis.opsForValue().set("revoked:sid:" + sid, "1", Duration.ofMinutes(1));

    assertThat(phoneTab.closeCode(5)).isEqualTo(4401);
    deliver(requested(UUID.randomUUID(), member("An"), laptop, Instant.now()));
    await(() -> !laptopTab.unreadCounts().isEmpty());
    assertThat(phoneTab.messages).isEmpty();
    assertThat(laptopTab.closed).isNotDone();
  }

  @Test
  void lockingAUserClosesEverySessionAndOldTicketsStopWorking() throws Exception {
    var binh = member("Bình");
    var one = open(binh);
    var two = open(otherSession(binh, UUID.randomUUID().toString()));
    String unused = ticket(binh);

    redis
        .opsForValue()
        .set("revoked:user:" + binh.id(), Instant.now().toString(), Duration.ofMinutes(1));

    assertThat(handshake(unused, WEB)).isEqualTo(401);
    assertThat(one.closeCode(5)).isEqualTo(4401);
    assertThat(two.closeCode(5)).isEqualTo(4401);
  }

  @Test
  void theEleventhConnectionIsClosedAndTheTenOthersStay() throws Exception {
    var binh = member("Bình");
    var tabs = IntStream.range(0, 10).mapToObj(i -> open(binh)).toList();

    assertThat(open(binh).closeCode(5)).isEqualTo(4429);
    assertThat(tabs).allMatch(tab -> !tab.closed.isDone());

    tabs.getFirst().socket.sendClose(1000, "");
    tabs.getFirst().closeCode(5);
    var again = open(binh);
    deliver(requested(UUID.randomUUID(), member("An"), binh, Instant.now()));
    await(() -> !again.unreadCounts().isEmpty());
  }

  @Test
  void connectionsAreClosedWhenSessionsCannotBeChecked() throws Exception {
    var tab = open(member("Bình"));
    var docker = REDIS.getDockerClient();
    docker.pauseContainerCmd(REDIS.getContainerId()).exec();
    try {
      assertThat(tab.closeCode(15)).isEqualTo(4503);
      assertThat(call("POST", "/api/notifications/ws-tickets", member("An").token()).statusCode())
          .isEqualTo(503);
    } finally {
      docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
    }
  }

  @Test
  void aTabThatStopsAnsweringIsDropped() {
    var binh = member("Bình");
    IntStream.range(0, 10).forEach(i -> openWithoutReading(binh));

    // Đủ 10 kết nối chết; chỉ mở thêm được khi chúng đã bị gỡ.
    await(
        () -> {
          var tab = open(binh);
          try {
            tab.closeCode(1);
            return false;
          } catch (Exception stillOpen) {
            return true;
          }
        });
  }
}
