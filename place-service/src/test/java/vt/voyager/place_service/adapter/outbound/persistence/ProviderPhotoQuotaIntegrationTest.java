package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.adapter.EmptyCatalogTestSupport;
import vt.voyager.place_service.adapter.outbound.persistence.repository.JdbcProviderPhotoQuota;

/** TC-023: mốc giới hạn, qua tháng và gọi đồng thời trên Postgres thật. */
class ProviderPhotoQuotaIntegrationTest extends EmptyCatalogTestSupport {
  static final YearMonth DEC = YearMonth.of(2026, 12);

  @Autowired JdbcClient jdbcClient;
  @Autowired TransactionTemplate tx;

  @BeforeEach
  void emptyQuota() {
    jdbc.update("delete from provider_photo_quota");
  }

  @Test
  void reservationThatReachesTheLimitExactlyIsAllowedThenRefused() {
    jdbc.update("insert into provider_photo_quota(month, calls) values ('2026-12', 4)");
    var quota = new JdbcProviderPhotoQuota(jdbcClient, tx, 8);

    assertThat(quota.tryReserve(DEC, 4)).isTrue();
    assertThat(calls("2026-12")).isEqualTo(8);
    assertThat(quota.tryReserve(DEC, 4)).isFalse();
    assertThat(calls("2026-12")).isEqualTo(8);
  }

  @Test
  void reservationThatWouldPassTheLimitIsRefused() {
    jdbc.update("insert into provider_photo_quota(month, calls) values ('2026-12', 5)");
    assertThat(new JdbcProviderPhotoQuota(jdbcClient, tx, 8).tryReserve(DEC, 4)).isFalse();
    assertThat(calls("2026-12")).isEqualTo(5);
  }

  @Test
  void aNewMonthStartsFromZero() {
    jdbc.update("insert into provider_photo_quota(month, calls) values ('2026-12', 8)");
    var quota = new JdbcProviderPhotoQuota(jdbcClient, tx, 8);

    assertThat(quota.tryReserve(YearMonth.of(2027, 1), 4)).isTrue();
    assertThat(calls("2027-01")).isEqualTo(4);
    assertThat(calls("2026-12")).isEqualTo(8);
  }

  @Test
  void concurrentReservationsNeverPassTheLimit() throws Exception {
    var quota = new JdbcProviderPhotoQuota(jdbcClient, tx, 400);
    var start = new CountDownLatch(1);
    List<Future<Boolean>> results = new ArrayList<>();
    try (var pool = Executors.newFixedThreadPool(32)) {
      for (int i = 0; i < 150; i++) {
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return quota.tryReserve(DEC, 4);
                }));
      }
      start.countDown();
      int granted = 0;
      for (var result : results) {
        granted += result.get() ? 1 : 0;
      }
      assertThat(granted).isEqualTo(100);
    }
    assertThat(calls("2026-12")).isEqualTo(400);
  }

  private int calls(String month) {
    return jdbc.queryForObject(
        "select calls from provider_photo_quota where month = ?", Integer.class, month);
  }
}
