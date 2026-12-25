package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.time.YearMonth;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.domain.port.ProviderPhotoQuota;

/**
 * Bộ đếm quota trên Postgres. Lệnh UPDATE có điều kiện khoá dòng của tháng, nên nhiều request
 * cùng lúc không bao giờ đẩy {@code calls} vượt giới hạn (EC-015, 03-design.md).
 */
public class JdbcProviderPhotoQuota implements ProviderPhotoQuota {
  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final int monthlyLimit;

  public JdbcProviderPhotoQuota(JdbcClient jdbc, TransactionTemplate tx, int monthlyLimit) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.monthlyLimit = monthlyLimit;
  }

  @Override
  public boolean tryReserve(YearMonth month, int calls) {
    String key = month.toString();
    return Boolean.TRUE.equals(
        tx.execute(
            status -> {
              jdbc.sql(
                      "insert into provider_photo_quota(month, calls) values (:m, 0)"
                          + " on conflict (month) do nothing")
                  .param("m", key)
                  .update();
              return jdbc.sql(
                          "update provider_photo_quota set calls = calls + :n"
                              + " where month = :m and calls + :n <= :limit")
                      .param("n", calls)
                      .param("m", key)
                      .param("limit", monthlyLimit)
                      .update()
                  == 1;
            }));
  }
}
