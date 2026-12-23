package vt.voyager.notification_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.notification_service.domain.aggregate.Presence;
import vt.voyager.notification_service.domain.value.UserId;

/** TC-028: máy trạng thái online, giờ do test đưa vào. */
class PresenceTest {
  private final Instant start = Instant.parse("2026-12-23T10:00:00Z");
  private final Presence presence = new Presence();
  private final UserId an = new UserId(UUID.randomUUID());

  @Test
  void theFirstConnectionMakesTheUserOnlineAndTheSecondChangesNothing() {
    assertThat(presence.isOnline(an)).isFalse();
    assertThat(presence.sync(an, () -> true, start)).isTrue();
    assertThat(presence.sync(an, () -> true, start)).isFalse();
    assertThat(presence.isOnline(an)).isTrue();
  }

  @Test
  void stillOnlineAfterFiveAndTwentyNineSecondsAndOfflineAfterThirtyOne() {
    presence.sync(an, () -> true, start);
    presence.sync(an, () -> false, start);

    for (int seconds : List.of(5, 29)) {
      assertThat(presence.expire(it -> false, start.plusSeconds(seconds))).isEmpty();
      assertThat(presence.isOnline(an)).isTrue();
    }
    assertThat(presence.expire(it -> false, start.plusSeconds(31))).containsExactly(an);
    assertThat(presence.isOnline(an)).isFalse();
    assertThat(presence.expire(it -> false, start.plusSeconds(60))).isEmpty();
  }

  @Test
  void comingBackWithinThirtySecondsIsNotAChange() {
    presence.sync(an, () -> true, start);
    presence.sync(an, () -> false, start);

    assertThat(presence.sync(an, () -> true, start.plusSeconds(29))).isFalse();
    assertThat(presence.expire(it -> true, start.plusSeconds(90))).isEmpty();
    // Lần rời sau tính lại từ đầu.
    presence.sync(an, () -> false, start.plusSeconds(100));
    assertThat(presence.expire(it -> false, start.plusSeconds(129))).isEmpty();
  }

  @Test
  void aRepeatedDisconnectDoesNotRestartTheWait() {
    presence.sync(an, () -> true, start);
    presence.sync(an, () -> false, start);
    presence.sync(an, () -> false, start.plusSeconds(20));

    assertThat(presence.expire(it -> false, start.plusSeconds(31))).containsExactly(an);
  }

  @Test
  void aRevokedLastSessionIsOfflineAtOnceEvenWhileWaiting() {
    presence.sync(an, () -> true, start);
    assertThat(presence.revoke(an, () -> true)).as("còn phiên khác").isFalse();
    presence.sync(an, () -> false, start);

    assertThat(presence.revoke(an, () -> false)).isTrue();
    assertThat(presence.isOnline(an)).isFalse();
    assertThat(presence.revoke(an, () -> false)).isFalse();
  }

  @Test
  void aConnectionLostWithoutACallbackStillExpires() {
    presence.sync(an, () -> true, start);

    assertThat(presence.expire(it -> false, start.plusSeconds(1))).isEmpty();
    assertThat(presence.expire(it -> false, start.plusSeconds(32))).containsExactly(an);
  }

  @Test
  void neverConnectedStaysOffline() {
    assertThat(presence.sync(an, () -> false, start)).isFalse();
    assertThat(presence.isOnline(an)).isFalse();
  }
}
