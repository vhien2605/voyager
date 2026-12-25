package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import vt.voyager.place_service.domain.port.PbfReader;
import vt.voyager.place_service.ingest.fixture.DanangMiniFixture;

/**
 * TC-017 (1), NFR-002: job nạp chạy trên {@code ingestTaskScheduler}; khi nó bị chặn, job theo lịch
 * mặc định (như job ảnh) vẫn chạy trên luồng {@code scheduling-}.
 */
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "voyager.photos.import.enabled=false",
      "voyager.storage.initialize=false",
      "voyager.ingest.enabled=true",
      "voyager.ingest.poll-interval=200ms",
      "spring.datasource.hikari.minimum-idle=1"
    })
class IngestSchedulingIntegrationTest {
  static final CountDownLatch ENTERED = new CountDownLatch(1);
  static final CountDownLatch RELEASE = new CountDownLatch(1);
  static final AtomicReference<String> INGEST_THREAD = new AtomicReference<>();
  static final Set<String> DEFAULT_THREADS = ConcurrentHashMap.newKeySet();

  @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void fixture(DynamicPropertyRegistry registry) throws IOException {
    Path file = DanangMiniFixture.write(Path.of("target", "ingest-it", "scheduling.osm.pbf"));
    registry.add("voyager.ingest.source-file", () -> file.toAbsolutePath().toString());
  }

  @TestConfiguration
  static class Config {
    @Bean
    @Primary
    PbfReader blockingReader() {
      return (file, visitor) -> {
        INGEST_THREAD.set(Thread.currentThread().getName());
        ENTERED.countDown();
        try {
          RELEASE.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      };
    }

    @Bean
    Ticker ticker() {
      return new Ticker();
    }
  }

  /** Đại diện cho job ảnh: {@code @Scheduled} không chỉ định scheduler. */
  static class Ticker {
    @Scheduled(fixedDelay = 50)
    void tick() {
      DEFAULT_THREADS.add(Thread.currentThread().getName());
    }
  }

  @Autowired JdbcTemplate jdbc;

  @Test
  void blockedIngestDoesNotStopTheDefaultScheduler() throws InterruptedException {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "insert into ingest_runs (id, province_code, status, stage, requested_at)"
            + " values (?, 'DA_NANG', 'PENDING', 'DOWNLOAD', now())",
        id);
    try {
      assertThat(ENTERED.await(20, TimeUnit.SECONDS)).as("worker đã vào bước SCAN").isTrue();
      assertThat(INGEST_THREAD.get()).startsWith("ingest-");
      DEFAULT_THREADS.clear();
      Thread.sleep(500);
      assertThat(DEFAULT_THREADS).isNotEmpty().allSatisfy(t -> assertThat(t).startsWith("scheduling-"));
    } finally {
      RELEASE.countDown();
    }
    long deadline = System.currentTimeMillis() + 20_000;
    String status = null;
    while (System.currentTimeMillis() < deadline) {
      status = jdbc.queryForObject("select status from ingest_runs where id = ?", String.class, id);
      if (status.equals("FAILED") || status.equals("SUCCEEDED")) {
        break;
      }
      Thread.sleep(100);
    }
    // Reader giả không phát ranh giới nào nên run kết thúc FAILED, không treo.
    assertThat(status).isEqualTo("FAILED");
  }
}
