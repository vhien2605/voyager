package vt.voyager.recommend_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;

class SyncMarkTest {
  private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
  private static final Duration EVERY = Duration.ofMinutes(10);

  @Test
  void aSourceNeverReconciledNeedsARebuildFromTheBeginning() {
    var mark = SyncMark.unknown("nguon");

    assertThat(mark.needsRebuild(NOW)).isTrue();
    assertThat(mark.isReady()).isFalse();
    assertThat(mark.readFrom()).isEqualTo(Instant.EPOCH);
  }

  @Test
  void aCompletedPassMovesTheMarkToWhenItBeganAndReadsTenMinutesBack() {
    var mark = SyncMark.unknown("nguon");
    mark.complete(NOW);

    assertThat(mark.isReady()).isTrue();
    assertThat(mark.mark()).isEqualTo(NOW);
    assertThat(mark.needsRebuild(NOW)).isFalse();
    assertThat(mark.readFrom()).isEqualTo(NOW.minus(Duration.ofMinutes(10)));
  }

  @Test
  void aMarkOlderThanThirtyDaysNeedsARebuild() {
    var mark = SyncMark.unknown("nguon");
    mark.complete(NOW);

    assertThat(mark.needsRebuild(NOW.plus(Duration.ofDays(30)))).isFalse();
    assertThat(mark.needsRebuild(NOW.plus(Duration.ofDays(30)).plusMillis(1))).isTrue();
  }

  @Test
  void aRebuildForgetsTheMarkUntilItCompletes() {
    var mark = SyncMark.unknown("nguon");
    mark.complete(NOW);
    mark.startRebuild();

    assertThat(mark.isReady()).isFalse();
    assertThat(mark.mark()).isNull();
    assertThat(mark.needsRebuild(NOW)).isTrue();
  }

  @Test
  void aPassIsDueAfterAStartAndThenEveryInterval() {
    var mark = SyncMark.unknown("nguon");
    assertThat(mark.isDue(NOW, NOW, EVERY)).isTrue();
    mark.complete(NOW);

    assertThat(mark.isDue(NOW.plusSeconds(60), NOW.plusSeconds(30), EVERY)).isTrue();
    assertThat(mark.isDue(NOW.plusSeconds(599), NOW, EVERY)).isFalse();
    assertThat(mark.isDue(NOW.plus(EVERY), NOW, EVERY)).isTrue();
  }
}
