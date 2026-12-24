package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** TC-015 của M16: event lặp, sai thứ tự và xử lý song song. */
class SocialEventIntegrationTest extends NotificationTestSupport {
  private static final int ROUNDS = 50;
  private final Instant now = Instant.now();
  private final UUID request = UUID.randomUUID();
  private Member an;
  private Member binh;

  @BeforeEach
  void members() {
    an = member("An");
    binh = member("Bình");
  }

  @Test
  void eachKindReachesTheRightPersonOnceEvenWhenDeliveredThreeTimes() {
    var events =
        List.of(
            requested(request, an, binh, now),
            accepted(request, an, binh, now.plusSeconds(1)),
            followed(an, binh, now.plusSeconds(2)),
            removed(an, binh, now.plusSeconds(3)));
    var tripled = new ArrayList<Event>();
    events.forEach(it -> tripled.addAll(List.of(it, it, it)));

    deliver(tripled.subList(0, 3).toArray(Event[]::new));
    deliver(tripled.subList(3, tripled.size()).toArray(Event[]::new));

    assertThat(kinds(binh)).containsExactlyInAnyOrder("FRIEND_REQUEST", "NEW_FOLLOWERS");
    assertThat(kinds(an)).containsExactly("FRIEND_ACCEPTED");
    assertThat(unread(binh)).isEqualTo(2);
  }

  @Test
  void aClosedInvitationLeavesNothingInEitherOrder() {
    deliver(requested(request, an, binh, now));
    assertThat(unread(binh)).isEqualTo(1);
    deliver(closed(request, an, binh, now.plusSeconds(1)));
    assertThat(unread(binh)).isZero();

    var early = UUID.randomUUID();
    deliver(closed(early, an, binh, now.plusSeconds(3)));
    deliver(requested(early, an, binh, now.plusSeconds(2)));
    assertThat(kinds(binh)).isEmpty();
  }

  @Test
  void anInvitationThatArrivesAfterItsAcceptanceIsNotShown() {
    deliver(accepted(request, an, binh, now.plusSeconds(1)));
    deliver(requested(request, an, binh, now));

    assertThat(kinds(binh)).isEmpty();
    assertThat(kinds(an)).containsExactly("FRIEND_ACCEPTED");
  }

  @Test
  void invitingAndAcceptingProcessedTogetherCloseEveryInvitation() {
    var events = new ArrayList<Event>();
    var requests = new ArrayList<UUID>();
    for (int round = 0; round < ROUNDS; round++) {
      var id = UUID.randomUUID();
      requests.add(id);
      events.add(requested(id, an, binh, now));
      events.add(accepted(id, an, binh, now.plusSeconds(1)));
    }
    deliver(events.toArray(Event[]::new));
    int shown = unread(binh);

    deliver(requests.stream().map(id -> requested(id, member("Chi"), binh, now)).toArray(Event[]::new));

    assertThat(unread(binh)).isEqualTo(shown);
    assertThat(unread(an)).isEqualTo(ROUNDS);
    assertThat(ready("notification.q.dlq")).isZero();
  }

  @Test
  void closingAndBlockingDeliveredThreeTimesChangeNothingMore() {
    var chi = member("Chi");
    var other = UUID.randomUUID();
    deliver(requested(request, an, binh, now), requested(other, chi, binh, now));
    var closing = closed(request, an, binh, now.plusSeconds(1));
    var blocking = blocked(binh, chi, now.plusSeconds(1));

    deliver(closing, closing, closing);
    assertThat(unread(binh)).isEqualTo(1);
    deliver(blocking, blocking, blocking);

    assertThat(kinds(binh)).isEmpty();
    assertThat(unread(binh)).isZero();
    assertThat(ready("notification.q.dlq")).isZero();
  }

  @Test
  void closingAnOldInvitationKeepsTheNewOne() {
    var again = UUID.randomUUID();
    deliver(requested(request, an, binh, now), requested(again, an, binh, now.plusSeconds(2)));
    deliver(closed(request, an, binh, now.plusSeconds(1)));

    assertThat(kinds(binh)).containsExactly("FRIEND_REQUEST");
  }

  @Test
  void blockingRemovesWhatWasBetweenThemOnBothSidesOnly() {
    var chi = member("Chi");
    deliver(
        requested(request, an, binh, now),
        accepted(UUID.randomUUID(), an, binh, now),
        followed(an, binh, now),
        followed(chi, binh, now));

    deliver(blocked(binh, an, now.plusSeconds(1)));

    assertThat(kinds(an)).isEmpty();
    var left = items(bell(binh, ""));
    assertThat(left).hasSize(1);
    assertThat(left.getFirst().get("people").get(0).get("displayName").asString()).isEqualTo("Chi");
    assertThat(left.getFirst().get("peopleCount").asInt()).isEqualTo(1);
  }

  @Test
  void aBlockThatArrivesEarlyDropsOlderEventsButKeepsNewerOnes() {
    deliver(blocked(binh, an, now));
    deliver(requested(request, an, binh, now.minusSeconds(1)), followed(an, binh, now.minusMillis(1)));
    assertThat(kinds(binh)).isEmpty();

    deliver(requested(UUID.randomUUID(), an, binh, now.plusSeconds(1)));
    assertThat(kinds(binh)).containsExactly("FRIEND_REQUEST");
  }

  @Test
  void aBlockThatArrivesLateKeepsTheInvitationSentAfterUnblocking() {
    deliver(requested(UUID.randomUUID(), an, binh, now.plusSeconds(1)));
    deliver(blocked(binh, an, now));

    assertThat(kinds(binh)).containsExactly("FRIEND_REQUEST");
  }

  @Test
  void anOlderBlockDoesNotPullTheCutOffBack() {
    deliver(blocked(binh, an, now.plusSeconds(10)));
    deliver(blocked(an, binh, now));
    deliver(requested(request, an, binh, now.plusSeconds(5)));

    assertThat(kinds(binh)).isEmpty();
  }

  @Test
  void openAndCloseProcessedTogetherNeverLeaveANotification() {
    var events = new ArrayList<Event>();
    for (int round = 0; round < ROUNDS; round++) {
      var id = UUID.randomUUID();
      events.add(requested(id, an, binh, now));
      events.add(closed(id, an, binh, now.plusSeconds(1)));
    }

    deliver(events.toArray(Event[]::new));

    assertThat(unread(binh)).isZero();
    assertThat(ready("notification.q.dlq")).isZero();
  }

  @Test
  void followersArrivingTogetherShareOneLineAndNobodyIsLost() {
    var events = new ArrayList<Event>();
    for (int i = 0; i < ROUNDS; i++) {
      events.add(followed(member("Fan " + i), binh, now.plusMillis(i)));
    }

    deliver(events.toArray(Event[]::new));

    var line = items(bell(binh, ""));
    assertThat(line).hasSize(1);
    assertThat(line.getFirst().get("peopleCount").asInt()).isEqualTo(ROUNDS);
    assertThat(line.getFirst().get("people")).hasSize(3);
    assertThat(line.getFirst().get("people").get(0).get("displayName").asString())
        .isEqualTo("Fan " + (ROUNDS - 1));
  }

  @Test
  void aBrokenMessageGoesToTheDeadLetterQueueAndAnUnknownTypeIsSkipped() {
    rabbit.execute(channel -> channel.queuePurge("notification.q.dlq"));
    sendRaw("social.friend.requested", "{\"eventId\":\"không phải uuid\"}");
    sendRaw(
        "social.friend.waved",
        "{\"eventId\":\"%s\",\"type\":\"social.friend.waved\",\"occurredAt\":\"%s\",\"payload\":{}}"
            .formatted(UUID.randomUUID(), now));

    await(() -> ready("notification.q.dlq") == 1 && ready("notification.q") == 0);
    deliver(requested(request, an, binh, now));

    assertThat(ready("notification.q.dlq")).isEqualTo(1);
    assertThat(kinds(binh)).containsExactly("FRIEND_REQUEST");
  }
}
