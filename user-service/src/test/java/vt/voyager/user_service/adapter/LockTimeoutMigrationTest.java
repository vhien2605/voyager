package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** SP-2: khai datasource như khi chạy thật (không qua ServiceConnection, nó tự tách Flyway). */
@Testcontainers
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "voyager.outbox.poll-interval=1h"
    })
class LockTimeoutMigrationTest {

  @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired DataSource dataSource;
  @Autowired Flyway flyway;

  @Test
  void onlyTheApplicationPoolGivesUpWaitingForALock() throws SQLException {
    assertThat(lockTimeout(dataSource)).isEqualTo("2s");
    assertThat(lockTimeout(flyway.getConfiguration().getDataSource())).isEqualTo("0");
  }

  private static String lockTimeout(DataSource source) throws SQLException {
    try (var connection = source.getConnection()) {
      return new JdbcTemplate(new SingleConnectionDataSource(connection, true))
          .queryForObject("show lock_timeout", String.class);
    }
  }
}
