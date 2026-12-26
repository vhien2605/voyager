package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** TC-019: nâng database M17 có 200.000 bài không viết lại bảng {@code posts}, bài cũ đều đã hiện. */
class PostPublishingMigrationTest {

  @Test
  void upgradingDoesNotRewritePostsAndEveryOldPostStaysVisible() {
    try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
      postgres.start();
      var source =
          new DriverManagerDataSource(
              postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
      var jdbc = new JdbcTemplate(source);
      Flyway.configure().dataSource(source).target("15").load().migrate();
      jdbc.update(
          "insert into posts (id, author_id, client_post_id, body, visibility, created_at)"
              + " select gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), 'bài ' || n,"
              + " 'PUBLIC', now() - n * interval '1 second' from generate_series(1, 200000) n");
      jdbc.update("insert into post_sends (author_id, sent_at) values (gen_random_uuid(), now())");
      var file = filenode(jdbc);
      long start = System.nanoTime();

      Flyway.configure().dataSource(source).load().migrate();

      var took = Duration.ofNanos(System.nanoTime() - start);
      System.out.println("Migration trên 200.000 bài: " + took.toMillis() + " ms");
      assertThat(filenode(jdbc)).isEqualTo(file);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from posts where published and index_version = 1", Long.class))
          .isEqualTo(200_000);
      assertThat(jdbc.queryForObject("select count(*) from post_sends", Long.class)).isEqualTo(1);
      assertThat(took).isLessThan(Duration.ofSeconds(30));
    }
  }

  private static long filenode(JdbcTemplate jdbc) {
    return jdbc.queryForObject("select pg_relation_filenode('posts')", Long.class);
  }
}
