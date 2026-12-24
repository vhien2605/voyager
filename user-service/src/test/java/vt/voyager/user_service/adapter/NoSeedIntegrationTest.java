package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** FR-015: ngoài profile development không có dữ liệu mẫu. */
@Testcontainers
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      // Không nghe RabbitMQ: broker đang chạy trên máy (stack dev) không được làm test đỏ (F-06).
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "voyager.outbox.poll-interval=1h"
    })
class NoSeedIntegrationTest {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  @Autowired JdbcTemplate jdbc;

  @Test
  void startsWithAnEmptyDatabase() {
    assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
  }
}
