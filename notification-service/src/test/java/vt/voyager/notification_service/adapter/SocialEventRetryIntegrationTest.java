package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;

/**
 * Database hỏng lâu thì event chờ ở hàng thử lại, không mất; tới muộn vẫn giữ đúng luật thứ tự.
 * Lỗi được tạo bằng trigger: không ghi được chuông của đúng một người.
 */
class SocialEventRetryIntegrationTest extends NotificationTestSupport {
  private final Instant now = Instant.now();
  private final UUID request = UUID.randomUUID();
  private Member an;
  private Member binh;

  @BeforeEach
  void members() {
    an = member("An");
    binh = member("Bình");
    rabbit.execute(channel -> channel.queuePurge("notification.q.dlq"));
  }

  @AfterEach
  void repairDatabase() {
    repair();
  }

  @Test
  void anOutageLongerThanAFewSecondsLosesNothing() throws Exception {
    breakBellOf(binh);
    var event = requested(request, an, binh, now);
    send(event);

    Thread.sleep(Duration.ofSeconds(5));
    assertThat(ready("notification.q.dlq")).isZero();
    repair();

    await(() -> handled(event));
    assertThat(kinds(binh)).containsExactly("FRIEND_REQUEST");
  }

  @Test
  void anInvitationRetriedAfterItWasClosedLeavesNothing() {
    breakBellOf(binh);
    var invitation = requested(request, an, binh, now);
    send(invitation);
    awaitWaiting();
    deliver(closed(request, an, binh, now.plusSeconds(1)));
    repair();

    await(() -> handled(invitation));
    assertThat(kinds(binh)).isEmpty();
    assertThat(ready("notification.q.dlq")).isZero();
  }

  @Test
  void anAcceptanceRetriedAfterTheFriendshipEndedIsStillShownOnce() {
    breakBellOf(an);
    var acceptance = accepted(request, an, binh, now);
    send(acceptance);
    awaitWaiting();
    deliver(removed(an, binh, now.plusSeconds(1)));
    repair();

    // Như khi tới đúng thứ tự: huỷ kết bạn không gỡ thông báo đã chấp nhận.
    await(() -> handled(acceptance));
    assertThat(kinds(an)).containsExactly("FRIEND_ACCEPTED");
    assertThat(kinds(binh)).isEmpty();
  }

  @Test
  void anInvitationRetriedAfterABlockIsDropped() {
    breakBellOf(binh);
    var invitation = requested(request, an, binh, now);
    send(invitation);
    awaitWaiting();
    deliver(blocked(binh, an, now.plusSeconds(1)));
    repair();

    await(() -> handled(invitation));
    assertThat(kinds(binh)).isEmpty();
  }

  @Test
  void othersAreHandledWhileFailedEventsWait() {
    breakBellOf(binh);
    var chi = member("Chi");
    // Nhiều hơn số consumer.
    var failing = new Event[8];
    for (int i = 0; i < failing.length; i++) {
      failing[i] = followed(member("Fan " + i), binh, now);
      send(failing[i]);
    }
    long started = System.nanoTime();

    deliver(requested(request, an, chi, now));

    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
    assertThat(kinds(chi)).containsExactly("FRIEND_REQUEST");
    repair();
    for (var event : failing) {
      await(() -> handled(event));
    }
    assertThat(items(bell(binh, "")).getFirst().get("peopleCount").asInt()).isEqualTo(8);
  }

  @Test
  void anEventStillFailingAfterTheLimitGoesToTheDeadLetterQueue() {
    breakBellOf(binh);
    var event = requested(request, an, binh, now);
    String body =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,\"occurredAt\":\"%s\",\"payload\":%s}"
            .formatted(event.id(), event.type(), event.at(), event.payload());
    rabbit.send(
        "voyager.user",
        event.type(),
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setHeader("x-first-failure", CLOCK.millis() - Duration.ofHours(25).toMillis())
            .build());

    await(() -> ready("notification.q.dlq") == 1);
    assertThat(handled(event)).isFalse();
  }

  private void awaitWaiting() {
    await(() -> ready("notification.q.retry") > 0);
  }

  private boolean handled(Event event) {
    return jdbc.queryForObject(
        "select count(*) from inbox_messages where event_id = ?", Integer.class, event.id())
        == 1;
  }

  private void breakBellOf(Member member) {
    jdbc.execute(
        "create function refuse_bell() returns trigger language plpgsql as $$ begin"
            + " if new.recipient_id = '"
            + member.id()
            + "' then raise exception 'database ngung'; end if; return new; end $$");
    jdbc.execute(
        "create trigger refuse_bell before insert on notifications"
            + " for each row execute function refuse_bell()");
  }

  private void repair() {
    jdbc.execute("drop trigger if exists refuse_bell on notifications");
    jdbc.execute("drop function if exists refuse_bell()");
  }
}
