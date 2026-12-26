package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import vt.voyager.community_service.adapter.outbound.persistence.repository.ConversationQueryAdapter;
import vt.voyager.community_service.adapter.outbound.persistence.repository.ConversationRepositoryImpl;
import vt.voyager.community_service.adapter.outbound.persistence.repository.SearchQueryAdapter;
import vt.voyager.community_service.application.usecase.SearchUseCase;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.UserId;

/**
 * TC-034: tìm trong 1 triệu tin của 5.000 cuộc, đúng các câu lệnh của use case. Chỉ chạy khi gọi
 * {@code -Dexplain=true}: nạp dữ liệu lâu.
 */
@EnabledIfSystemProperty(named = "explain", matches = "true")
class SearchQueryPlanTest {
  /** Phổ biến, hiếm (10 tin mỗi người), không có, 2 ký tự hay gặp, 2 ký tự không có. */
  private static final List<String> WORDS = List.of("hẹn", "zanzibar", "qwxkj", "ăn", "qz");

  /** 20 người ở 200 cuộc, một người ở 5 cuộc. */
  private final List<UUID> people = new ArrayList<>();

  @Test
  void everyKindOfWordAnswersWithinTheLimit() throws Exception {
    try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
      postgres.start();
      var admin =
          new DriverManagerDataSource(
              postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
      Flyway.configure().dataSource(admin).target("5").load().migrate();
      var jdbc = JdbcClient.create(admin);
      load(jdbc);
      long started = System.nanoTime();
      Flyway.configure().dataSource(admin).load().migrate();
      System.out.printf("V7 trên 1 triệu tin: %d ms%n", millis(started));
      jdbc.sql("vacuum analyze").update();

      alone(postgres);
      long worst = together(postgres);
      plans(postgres);
      assertThat(worst).isLessThanOrEqualTo(1000);
    }
  }

  private void load(JdbcClient jdbc) {
    for (int i = 0; i <= 20; i++) {
      people.add(UUID.randomUUID());
    }
    jdbc.sql(
            "insert into conversations (id, kind, name, last_seq, last_message_at, created_at)"
                + " select md5('c' || n)::uuid, 'GROUP', 'Nhóm ' || n, 200,"
                + " now() - n * interval '1 second', now() from generate_series(1, 5000) n")
        .update();
    jdbc.sql(
            "insert into conversation_members (conversation_id, user_id, role, joined_at)"
                + " select md5('c' || n)::uuid, gen_random_uuid(), 'MEMBER', now()"
                + " from generate_series(1, 5000) n")
        .update();
    // Người thứ i ở các cuộc i*200+1..i*200+200; người cuối ở 5 cuộc.
    for (int i = 0; i <= 20; i++) {
      jdbc.sql(
              "insert into conversation_members (conversation_id, user_id, role, joined_at)"
                  + " select md5('c' || n)::uuid, :user, 'MEMBER', now()"
                  + " from generate_series(:from, :to) n")
          .param("user", people.get(i))
          .param("from", i * 200 + 1)
          .param("to", i < 20 ? i * 200 + 200 : i * 200 + 5)
          .update();
    }
    // Chèn xen kẽ giữa các cuộc như khi chạy thật: tin của một cuộc không nằm liền nhau.
    jdbc.sql(
            "insert into messages (conversation_id, seq, sender_id, client_message_id, kind, body,"
                + " sent_at) select md5('c' || c)::uuid, s, gen_random_uuid(), gen_random_uuid(),"
                + " 'TEXT', case when (c + s) % 3 = 0 then 'Mình hẹn nhau ' else 'Chuyến đi ' end"
                + " || (array['Đà Nẵng','Hội An','Huế','Sa Pa','Đà Lạt','ăn tối','vé máy bay',"
                + "'khách sạn'])[1 + (c * 7 + s) % 8] || ' ' || md5(c || '-' || s)"
                + " || case when c % 20 = 1 and s = 100 then ' zanzibar' else '' end,"
                + " timestamptz '2026-01-01' + (s * 5000 + c) * interval '1 second'"
                + " from generate_series(1, 200) s, generate_series(1, 5000) c")
        .update();
  }

  private SearchUseCase useCase(DataSource dataSource) {
    var jdbc = JdbcClient.create(dataSource);
    return new SearchUseCase(
        new ConversationRepositoryImpl(jdbc),
        new ConversationQueryAdapter(jdbc),
        new SearchQueryAdapter(jdbc, new DataSourceTransactionManager(dataSource)),
        // Tìm kiếm chỉ dùng find.
        new UserDirectoryPort() {
          @Override
          public Map<UserId, Person> find(Collection<UserId> users) {
            return Map.of();
          }

          @Override
          public Map<UserId, Person> require(Collection<UserId> users) {
            throw new UnsupportedOperationException();
          }
        });
  }

  /** Một người, một kết nối, 12 lần: PostgreSQL có thể đổi sang kế hoạch chung sau lần thứ 10. */
  private void alone(PostgreSQLContainer postgres) {
    for (var person : List.of(people.get(0), people.get(20))) {
      for (var word : WORDS) {
        try (var one = single(postgres)) {
          var search = useCase(one);
          var times = new ArrayList<Long>();
          int hits = 0;
          for (int i = 0; i < 15; i++) {
            long started = System.nanoTime();
            hits = search.search(person, word, null, null).messages().size();
            times.add(millis(started));
          }
          System.out.printf(
              "một người, %s cuộc, '%s': %d tin, ms từng lần %s%n",
              person.equals(people.get(20)) ? "5" : "200", word, hits, times);
        }
      }
    }
  }

  /** 20 người cùng lúc qua 10 kết nối như pool của service; trả p95 lớn nhất của các loại. */
  private long together(PostgreSQLContainer postgres) throws Exception {
    long worst = 0;
    try (var pool = new HikariDataSource()) {
      pool.setJdbcUrl(postgres.getJdbcUrl());
      pool.setUsername(postgres.getUsername());
      pool.setPassword(postgres.getPassword());
      pool.setMaximumPoolSize(10);
      // Kế hoạch sai thì hỏng ngay, không chiếm chỗ Maven hàng chục phút.
      pool.setConnectionInitSql("set statement_timeout = '5s'");
      var search = useCase(pool);
      for (var word : WORDS) {
        var times = Collections.synchronizedList(new ArrayList<Long>());
        var tasks = new ArrayList<Callable<Void>>();
        for (var person : people.subList(0, 20)) {
          tasks.add(
              () -> {
                for (int i = 0; i < 5; i++) {
                  long started = System.nanoTime();
                  search.search(person, word, null, null);
                  times.add(millis(started));
                }
                return null;
              });
        }
        HttpTestSupport.together(tasks);
        Collections.sort(times);
        long p95 = times.get(times.size() * 95 / 100);
        System.out.printf(
            "20 người, '%s': p50 %d ms, p95 %d ms, max %d ms%n",
            word, times.get(times.size() / 2), p95, times.getLast());
        worst = Math.max(worst, p95);
      }
    }
    return worst;
  }

  /** Kế hoạch của lần 1 và lần 12 của câu tìm tin, do auto_explain ghi. */
  private void plans(PostgreSQLContainer postgres) {
    for (var person : List.of(people.get(0), people.get(20))) {
      for (var word : WORDS) {
        try (var one = single(postgres)) {
          var jdbc = JdbcClient.create(one);
          jdbc.sql("load 'auto_explain'").update();
          for (var setting :
              List.of("log_min_duration = 0", "log_analyze = on", "log_buffers = on")) {
            jdbc.sql("set auto_explain." + setting).update();
          }
          var repository = new SearchQueryAdapter(jdbc, new DataSourceTransactionManager(one));
          for (int i = 1; i <= 12; i++) {
            int before = postgres.getLogs().length();
            repository.messages(
                new vt.voyager.community_service.domain.value.UserId(person),
                vt.voyager.community_service.domain.value.SearchTerm.of(word),
                null,
                null,
                21);
            if (i == 1 || i == 12) {
              System.out.printf(
                  "--- kế hoạch: %s cuộc, '%s', lần %d%n%s%n",
                  person.equals(people.get(20)) ? "5" : "200",
                  word,
                  i,
                  postgres.getLogs().substring(before));
            }
          }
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

  private static long millis(long since) {
    return (System.nanoTime() - since) / 1_000_000;
  }
}
