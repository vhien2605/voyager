package vt.voyager.messaging_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.messaging_service.domain.aggregate.VideoQuota;
import vt.voyager.messaging_service.domain.aggregate.VideoUse;
import vt.voyager.messaging_service.domain.exception.VideoLimitException;
import vt.voyager.messaging_service.domain.value.AttachmentId;
import vt.voyager.messaging_service.domain.value.UserId;

class VideoQuotaTest {
  private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

  private final UserId owner = new UserId(UUID.randomUUID());

  private static AttachmentId video() {
    return new AttachmentId(UUID.randomUUID());
  }

  /** {@code count} lượt chưa gửi, xin cách nhau một giây, lượt đầu lúc {@code NOW}. */
  private VideoQuota with(int count) {
    var uses = new ArrayList<VideoUse>();
    for (int i = 0; i < count; i++) {
      uses.add(VideoUse.reconstitute(video(), NOW.plusSeconds(i), null));
    }
    return VideoQuota.reconstitute(owner, uses);
  }

  @Test
  void theNineteenthAndTwentiethAreTakenTheTwentyFirstIsNot() {
    var quota = with(18);
    var nineteenth = video();
    var twentieth = video();
    var at = NOW.plusSeconds(60);

    quota.ask(nineteenth, at);
    quota.ask(twentieth, at);

    assertThatThrownBy(() -> quota.ask(video(), at))
        .isInstanceOfSatisfying(
            VideoLimitException.class,
            it -> assertThat(it.getRetryAt()).isEqualTo(NOW.plus(Duration.ofHours(1))));
    assertThat(quota.added()).extracting(VideoUse::id).containsExactly(nineteenth, twentieth);
    assertThat(quota.changed()).isEmpty();
  }

  @Test
  void anUnsentUseStopsCountingAfterAnHour() {
    var quota = with(20);

    assertThatThrownBy(
            () -> quota.ask(video(), NOW.plus(Duration.ofHours(1)).minusNanos(1000)))
        .isInstanceOf(VideoLimitException.class);
    quota.ask(video(), NOW.plus(Duration.ofHours(1)));
  }

  @Test
  void aSentUseCountsForTwentyFourHoursAndIsTheOnlyOneWrittenBack() {
    var sent = video();
    var uses = new ArrayList<>(List.of(VideoUse.reconstitute(sent, NOW, null)));
    for (int i = 0; i < 19; i++) {
      uses.add(VideoUse.reconstitute(video(), NOW, NOW.plusSeconds(100)));
    }
    var quota = VideoQuota.reconstitute(owner, uses);

    quota.markSent(sent, NOW.plusSeconds(10));
    quota.markSent(video(), NOW.plusSeconds(10));

    assertThat(quota.changed()).extracting(VideoUse::id).containsExactly(sent);
    assertThat(quota.changed().getFirst().sentAt()).isEqualTo(NOW.plusSeconds(10));
    assertThat(quota.added()).isEmpty();
    assertThatThrownBy(() -> quota.ask(video(), NOW.plus(Duration.ofHours(23))))
        .isInstanceOfSatisfying(
            VideoLimitException.class,
            it ->
                assertThat(it.getRetryAt())
                    .isEqualTo(NOW.plusSeconds(10).plus(Duration.ofHours(24))));
    quota.ask(video(), NOW.plusSeconds(10).plus(Duration.ofHours(24)));
  }

  @Test
  void twoUsesAskedAtTheSameMomentCountAsTwo() {
    var one = VideoUse.reconstitute(video(), NOW, null);
    var other = VideoUse.reconstitute(video(), NOW, null);

    assertThat(one).isNotEqualTo(other);
    assertThat(VideoQuota.reconstitute(owner, List.of()).id()).isEqualTo(owner);
    assertThat(with(1)).isEqualTo(with(2)).hasSameHashCodeAs(with(2));
  }
}
