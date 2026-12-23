package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** TC-001 của M16: tài khoản có trước migration cũng có @username. */
@Testcontainers
class UsernameMigrationTest {
  @Container
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  @Test
  void everyExistingAccountGetsItsOwnNameUnrelatedToTheEmail() {
    var source =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    var jdbc = new JdbcTemplate(source);
    Flyway.configure().dataSource(source).target("6").load().migrate();
    jdbc.update(
        "insert into users (user_id, email, display_name, language, currency)"
            + " select gen_random_uuid(), 'nguoicu' || n || '@example.test', 'Người ' || n, 'vi', 'VND'"
            + " from generate_series(1, 1000) n");

    Flyway.configure().dataSource(source).load().migrate();

    assertThat(count(jdbc, "select count(distinct username_key) from usernames")).isEqualTo(1000);
    assertThat(count(jdbc, "select count(distinct user_id) from usernames where held_until is null"))
        .isEqualTo(1000);
    assertThat(count(jdbc, "select count(*) from usernames where username_key !~ '^user_[a-z0-9]{10}$'"))
        .isZero();
    assertThat(
            count(
                jdbc,
                "select count(*) from usernames n join users u using (user_id)"
                    + " where strpos(n.username_key, split_part(u.email, '@', 1)) > 0"))
        .isZero();
    assertThat(count(jdbc, "select count(*) from users where visibility = 'MEMBERS'")).isEqualTo(1000);
  }

  private static int count(JdbcTemplate jdbc, String sql) {
    return jdbc.queryForObject(sql, Integer.class);
  }
}
