package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.aggregate.Contributor;
import vt.voyager.place_service.domain.exception.ContributorLockedException;
import vt.voyager.place_service.domain.exception.ReviewLimitException;
import vt.voyager.place_service.domain.value.UserId;

/** TC-001: D21, 10 đánh giá mới trong 24 giờ trượt. */
class ContributorTest {
  static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");

  @Test
  void lanThu11BiTuChoiKemGioVietTiepDuoc() {
    var contributor = new Contributor(new UserId(UUID.randomUUID()), false, List.of());
    for (int i = 0; i < 10; i++) {
      contributor.send(NOW.plusSeconds(i));
    }
    assertThatThrownBy(() -> contributor.send(NOW.plusSeconds(60)))
        .isInstanceOfSatisfying(
            ReviewLimitException.class,
            e -> assertThat(e.retryAt()).isEqualTo(NOW.plus(Duration.ofHours(24))));
    assertThat(contributor.sends()).hasSize(10);

    // Đúng 24 giờ sau lượt đầu thì được, và lượt cũ bị bỏ.
    contributor.send(NOW.plus(Duration.ofHours(24)));
    assertThat(contributor.sends()).hasSize(10).doesNotContain(NOW);
  }

  @Test
  void dangBiKhoaThiKhongLamDuocGi() {
    var contributor = new Contributor(new UserId(UUID.randomUUID()), false, List.of());
    contributor.requireActive();
    contributor.lock();
    assertThat(contributor.locked()).isTrue();
    assertThatThrownBy(contributor::requireActive).isInstanceOf(ContributorLockedException.class);
    contributor.unlock();
    contributor.requireActive();
  }
}
