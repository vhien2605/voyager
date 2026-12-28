package vt.voyager.place_service.adapter.outbound.persistence.repository;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Giới hạn chờ khoá của riêng giao dịch đang chạy: pool dùng chung với job nạp nên không đặt cho cả
 * kết nối. Quá hạn thì API trả 409.
 */
final class LockTimeout {
  private LockTimeout() {}

  static void apply(JdbcClient jdbc) {
    jdbc.sql("set local lock_timeout = '2s'").update();
  }
}
