package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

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
      // Cùng hình dạng với một dòng của GET /api/notifications.
      assertThat(created.getFirst().get("data")).isEqualTo(items(bell(binh, "")).getFirst());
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
