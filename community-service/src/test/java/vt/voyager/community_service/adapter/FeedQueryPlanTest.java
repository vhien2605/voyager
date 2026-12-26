package vt.voyager.community_service.adapter;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import vt.voyager.community_service.adapter.outbound.persistence.repository.FeedQueryAdapter;
import vt.voyager.community_service.application.dto.FeedSlice;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Số đo để chọn ngưỡng "ít người quen" và kế hoạch của ba câu bảng tin, chạy 30 lần trên một kết
 * nối (PostgreSQL có thể đổi sang kế hoạch chung). Chỉ chạy khi gọi {@code -Dexplain=true}.
 */
@EnabledIfSystemProperty(named = "explain", matches = "true")
class FeedQueryPlanTest {
  private static final int RUNS = 30;
  private static final int PAGE = 11;

  private final Instant newest = Instant.now().truncatedTo(ChronoUnit.MICROS);

  @Test
  void measureAndExplain() {
    try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
      postgres.start();
      var admin =
          new DriverManagerDataSource(
              postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
      Flyway.configure().dataSource(admin).load().migrate();
      FeedData.load(new JdbcTemplate(admin), newest);
      var deep = new PostPosition(newest.minusSeconds(100_000), new UUID(0, 0));
      sizes(postgres, deep);
      plans(postgres, deep);
      sliced(postgres, deep);
    }
  }

  private static Viewer viewer(List<UUID> authors) {
    Set<UserId> friends = new HashSet<>();
    authors.subList(0, authors.size() / 3).forEach(it -> friends.add(new UserId(it)));
    return new Viewer(new UserId(UUID.randomUUID()), new Circle(friends, Set.of(), Set.of()), false);
  }

  private static Set<UserId> ids(List<UUID> authors) {
    var ids = new HashSet<UserId>();
    authors.forEach(it -> ids.add(new UserId(it)));
    return ids;
  }

  private void sizes(PostgreSQLContainer postgres, PostPosition deep) {
    var random = new Random(1);
    for (int size : new int[] {1, 3, 10, 30, 60, 100, 200, 300, 600, 1000, 1500}) {
      for (boolean cold : new boolean[] {false, true}) {
        var authors = new ArrayList<UUID>();
        for (int i = 0; i < size; i++) {
          authors.add(
              FeedData.author(cold ? 8501 + random.nextInt(1500) : 1 + random.nextInt(8500)));
        }
        var viewer = viewer(authors);
        for (var after : new PostPosition[] {null, deep}) {
          try (var one = single(postgres)) {
            var repository = new FeedQueryAdapter(JdbcClient.create(one));
            System.out.printf(
                "%d người%s%s: bước 1 %s; bước 2 %s%n",
                size,
                cold ? " lâu không đăng" : "",
                after == null ? "" : ", trang sâu",
                time(() -> repository.amongNewest(viewer, ids(authors), FeedSlice.ALL, after, PAGE)),
                time(() -> repository.byAuthors(viewer, ids(authors), FeedSlice.ALL, after, PAGE)));
          }
        }
      }
    }
  }

  private static String time(Supplier<List<Post>> query) {
    var times = new ArrayList<Long>();
    int found = 0;
    for (int i = 0; i < RUNS; i++) {
      long started = System.nanoTime();
      found = query.get().size();
      times.add((System.nanoTime() - started) / 1000);
    }
    long last = times.getLast();
    Collections.sort(times);
    return "trung vị %.1f ms, max %.1f ms, lần 30 %.1f ms, %d bài"
        .formatted(
            times.get(RUNS / 2) / 1000.0, times.getLast() / 1000.0, last / 1000.0, found);
  }

  private void plans(PostgreSQLContainer postgres, PostPosition deep) {
    var active = FeedData.authors(1, 1500);
    var cold = FeedData.authors(8501, 10_000);
    var few = FeedData.authors(1, 3);
    for (var after : new PostPosition[] {null, deep}) {
      explain(postgres, "bước 1, 1.500 người", after,
          r -> r.amongNewest(viewer(active), ids(active), FeedSlice.ALL, after, PAGE));
      explain(postgres, "bước 1, 1.500 người lâu không đăng", after,
          r -> r.amongNewest(viewer(cold), ids(cold), FeedSlice.ALL, after, PAGE));
      var thousand = FeedData.authors(8501, 9500);
      explain(postgres, "bước 2, 1.000 người lâu không đăng", after,
          r -> r.byAuthors(viewer(thousand), ids(thousand), FeedSlice.ALL, after, PAGE));
      explain(postgres, "bước 2, 1.500 người lâu không đăng", after,
          r -> r.byAuthors(viewer(cold), ids(cold), FeedSlice.ALL, after, PAGE));
      explain(postgres, "bước 2, 3 người", after,
          r -> r.byAuthors(viewer(few), ids(few), FeedSlice.ALL, after, PAGE));
      explain(postgres, "PUBLIC, trừ 1.500 người", after,
          r -> r.fromOthers(viewer(active), ids(active), FeedSlice.ALL, after, PAGE));
    }
  }

  /** Các câu có điều kiện của bảng tin trộn: nhóm theo giờ, bỏ 500 mã, đọc theo mã. */
  private void sliced(PostgreSQLContainer postgres, PostPosition deep) {
    var active = FeedData.authors(1, 1500);
    var cold = FeedData.authors(8501, 10_000);
    var some =
        JdbcClient.create(single(postgres))
            .sql("select id from posts where visibility = 'PUBLIC' order by created_at desc limit 500")
            .query(UUID.class)
            .set();
    var recent = new FeedSlice(newest, newest.minusSeconds(150_000), some);
    var old = new FeedSlice(newest.minusSeconds(150_000), null, Set.of());
    for (var after : new PostPosition[] {null, deep}) {
      for (var slice : List.of(recent, old)) {
        var name = slice == recent ? ", trong mốc, bỏ 500 mã" : ", cũ hơn mốc";
        explain(postgres, "bước 1, 1.500 người" + name, after,
            r -> r.amongNewest(viewer(active), ids(active), slice, after, PAGE));
        explain(postgres, "bước 2, 1.500 người lâu không đăng" + name, after,
            r -> r.byAuthors(viewer(cold), ids(cold), slice, after, PAGE));
        explain(postgres, "PUBLIC, trừ 1.500 người" + name, after,
            r -> r.fromOthers(viewer(active), ids(active), slice, after, PAGE));
      }
      explain(postgres, "theo 500 mã", after,
          r -> r.byIds(viewer(active), ids(active), some, FeedSlice.ALL, after, PAGE));
    }
  }

  private interface Query {
    List<Post> run(FeedQueryAdapter repository);
  }

  /** Kế hoạch của lần 1 và lần 30, do auto_explain ghi. */
  private void explain(
      PostgreSQLContainer postgres, String name, PostPosition after, Query query) {
    try (var one = single(postgres)) {
      var jdbc = JdbcClient.create(one);
      jdbc.sql("load 'auto_explain'").update();
      for (var setting : List.of("log_min_duration = 0", "log_analyze = on")) {
        jdbc.sql("set auto_explain." + setting).update();
      }
      var repository = new FeedQueryAdapter(jdbc);
      for (int i = 1; i <= RUNS; i++) {
        int before = postgres.getLogs().length();
        query.run(repository);
        if (i == 1 || i == RUNS) {
          var plan = postgres.getLogs().substring(before);
          // Mảng 1.500 mã làm log khó đọc.
          System.out.printf(
              "--- kế hoạch: %s%s, lần %d%n%s%n",
              name,
              after == null ? "" : ", trang sâu",
              i,
              plan.replaceAll("\\{[^}]{100,}\\}", "{…}"));
        }
      }
    }
  }

  private static SingleConnectionDataSource single(PostgreSQLContainer postgres) {
    var source =
        new SingleConnectionDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword(), true);
    source.setAutoCommit(true);
    JdbcClient.create(source).sql("set statement_timeout = '5s'").update();
    return source;
  }
}
