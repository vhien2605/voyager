package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.PostQuota;
import vt.voyager.community_service.domain.exception.PostLimitException;
import vt.voyager.community_service.domain.value.UserId;

/** TC-006: 50 bài trong bất kỳ 24 giờ nào. */
class PostQuotaTest {
  private static final Instant NOW = Instant.parse("2026-12-25T10:00:00.123456Z");

  private final UserId owner = new UserId(UUID.randomUUID());

  private static List<Instant> anHourAgo(int count, Instant... more) {
    var sends = new ArrayList<>(Collections.nCopies(count, NOW.minus(Duration.ofHours(1))));
    sends.addAll(List.of(more));
    return sends;
  }

  private PostQuota with(List<Instant> sends) {
    return PostQuota.reconstitute(owner, sends);
  }

  private static void assertFullUntil(PostQuota quota, Instant retryAt) {
    assertThatThrownBy(() -> quota.take(NOW))
        .isInstanceOfSatisfying(
            PostLimitException.class, it -> assertThat(it.getRetryAt()).isEqualTo(retryAt));
    assertThat(quota.added()).isEmpty();
  }

  @Test
  void theFiftiethIsTakenAndCountsAtOnce() {
    var quota = with(anHourAgo(49));

    quota.take(NOW);

    assertThat(quota.id()).isEqualTo(owner);
    assertThat(quota.added()).containsExactly(NOW);
    assertThatThrownBy(() -> quota.take(NOW)).isInstanceOf(PostLimitException.class);
    assertThat(quota.added()).containsExactly(NOW);
  }

  @Test
  void aSendExactly24HoursAgoNoLongerCounts() {
    var quota = with(anHourAgo(49, NOW.minus(Duration.ofHours(24))));

    quota.take(NOW);

    assertThat(quota.added()).containsExactly(NOW);
  }

  @Test
  void aFullQuotaSaysWhenTheNextOneIsFree() {
    var almost = NOW.minus(Duration.ofHours(24)).plusMillis(1);

    assertFullUntil(with(anHourAgo(49, almost)), NOW.plusMillis(1));
    // Quá 50 (đổi giới hạn, dữ liệu cũ): phải chờ đủ cho còn 49.
    assertFullUntil(
        with(anHourAgo(49, almost, NOW)),
        NOW.minus(Duration.ofHours(1)).plus(Duration.ofHours(24)));
  }

  @Test
  void quotasOfTheSameOwnerAreTheSameOne() {
    assertThat(with(List.of())).isEqualTo(with(List.of(NOW))).hasSameHashCodeAs(with(List.of()));
  }
}
