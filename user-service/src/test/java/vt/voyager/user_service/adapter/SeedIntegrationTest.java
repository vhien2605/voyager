package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** TC-021, FR-015: profile development có sẵn hồ sơ của 4 tài khoản mẫu. */
@Testcontainers
@ActiveProfiles("development")
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      // Không nghe RabbitMQ: broker đang chạy trên máy (stack dev) không được làm test đỏ (F-06).
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "voyager.outbox.poll-interval=1h"
    })
class SeedIntegrationTest {

  // Database riêng để dữ liệu seed không lọt sang test khác.
  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  private static final List<String> EMAILS =
      List.of(
          "user@voyager.test",
          "moderator@voyager.test",
          "admin@voyager.test",
          "superadmin@voyager.test");

  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;

  @Test
  void seedsTheFourSampleProfilesOnceEvenWhenRunAgain() {
    assertSeeded();

    new ResourceDatabasePopulator(new ClassPathResource("db/seed/data.sql")).execute(dataSource);

    assertSeeded();
  }

  @Test
  void seededProfilesUseTheSameIdsAsTheKeycloakAccounts() throws IOException {
    String realm = Files.readString(Path.of("../infra/keycloak/voyager-realm.json"));

    var rows = jdbc.queryForList("select user_id, email from users order by email");
    assertThat(rows).hasSize(4);

    for (var row : rows) {
      var account =
          Pattern.compile(
              "\"id\": \""
                  + row.get("user_id")
                  + "\",\\s*\"username\": \""
                  + row.get("email")
                  + "\"");
      assertThat(account.matcher(realm).find()).as((String) row.get("email")).isTrue();
    }
  }

  private void assertSeeded() {
    assertThat(jdbc.queryForList("select email from users", String.class))
        .containsExactlyInAnyOrderElementsOf(EMAILS);
    assertThat(jdbc.queryForObject("select count(*) from ai_consents where enabled", Integer.class))
        .isEqualTo(16);
  }
}
