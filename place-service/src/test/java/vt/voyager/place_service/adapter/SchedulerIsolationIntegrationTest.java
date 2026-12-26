package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import vt.voyager.place_service.adapter.outbound.client.OsmpbfPbfReader;
import vt.voyager.place_service.domain.port.PbfReader;
import vt.voyager.place_service.ingest.fixture.DanangMiniFixture;

/**
 * TC-015 (place-coverage), NFR-002, ADR-023: khi Ingest Run bị chặn, CommonsPhotoResolver và
 * Google Link vẫn chạy trên {@code ingestTaskScheduler} (4 luồng). Commons và Google đều là giả.
 */
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "voyager.photos.import.enabled=false",
      "voyager.storage.initialize=false",
      "voyager.ingest.enabled=true",
      "voyager.ingest.poll-interval=200ms",
      "voyager.commons.enabled=true",
      "voyager.commons.poll-interval=300ms",
      "voyager.google.api-key=test-key",
      "voyager.google.link.poll-interval=300ms",
      "spring.datasource.hikari.minimum-idle=1"
    })
class SchedulerIsolationIntegrationTest {
  static final CountDownLatch ENTERED = new CountDownLatch(1);
  static final CountDownLatch RELEASE = new CountDownLatch(1);
  static final AtomicInteger COMMONS_REQUESTS = new AtomicInteger();
  static final AtomicInteger GOOGLE_REQUESTS = new AtomicInteger();
  static final HttpServer FAKES = fakes();

  @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  static {
    POSTGRES.start();
  }

  static HttpServer fakes() {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      server.createContext(
          "/w/api.php",
          exchange -> {
            COMMONS_REQUESTS.incrementAndGet();
            reply(exchange, "{\"query\":{\"pages\":[]}}");
          });
      server.createContext(
          "/v1/",
          exchange -> {
            GOOGLE_REQUESTS.incrementAndGet();
            reply(exchange, "{}");
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static void reply(com.sun.net.httpserver.HttpExchange exchange, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(200, bytes.length);
    exchange.getResponseBody().write(bytes);
    exchange.close();
  }

  @AfterAll
  static void stopFakes() {
    FAKES.stop(0);
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) throws IOException {
    Path file = DanangMiniFixture.write(Path.of("target", "ingest-it", "isolation.osm.pbf"));
    String base = "http://127.0.0.1:" + FAKES.getAddress().getPort();
    registry.add("voyager.ingest.source-file", () -> file.toAbsolutePath().toString());
    registry.add("voyager.commons.endpoint", () -> base + "/w/api.php");
    registry.add("voyager.google.base-url", () -> base);
  }

  @TestConfiguration
  static class Config {
    @Bean
    @Primary
    PbfReader blockingReader(OsmpbfPbfReader real) {
      return (file, visitor) -> {
        ENTERED.countDown();
        try {
          RELEASE.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
        real.read(file, visitor);
      };
    }
  }

  @Autowired JdbcTemplate jdbc;

  @Test
  void blockedIngestDoesNotStopThePhotoJobs() throws InterruptedException {
    String seed = "3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001";
    jdbc.update(
        "insert into photo_candidates (id, place_id, source, file_title, next_attempt_at)"
            + " values (gen_random_uuid(), ?::uuid, 'OSM_TAG', 'Isolation.jpg', now() - interval '1 minute')",
        seed);
    jdbc.update(
        "insert into google_place_links (place_id, next_attempt_at) values (?::uuid, now() - interval '1 minute')"
            + " on conflict (place_id) do update set status = 'PENDING', next_attempt_at = excluded.next_attempt_at",
        seed);
    UUID id = UUID.randomUUID();
    jdbc.update(
        "insert into ingest_runs (id, province_code, status, stage, requested_at)"
            + " values (?, 'DA_NANG', 'PENDING', 'DOWNLOAD', now())",
        id);
    try {
      assertThat(ENTERED.await(20, TimeUnit.SECONDS)).as("worker đang bị chặn ở bước SCAN").isTrue();
      int commonsBefore = COMMONS_REQUESTS.get();
      int googleBefore = GOOGLE_REQUESTS.get();
      long deadline = System.currentTimeMillis() + 20_000;
      while (System.currentTimeMillis() < deadline
          && (COMMONS_REQUESTS.get() == commonsBefore || GOOGLE_REQUESTS.get() == googleBefore)) {
        Thread.sleep(100);
      }
      assertThat(COMMONS_REQUESTS.get()).as("Commons giả nhận request").isGreaterThan(commonsBefore);
      assertThat(GOOGLE_REQUESTS.get()).as("Google giả nhận request").isGreaterThan(googleBefore);
    } finally {
      RELEASE.countDown();
    }
    long deadline = System.currentTimeMillis() + 30_000;
    String status = null;
    while (System.currentTimeMillis() < deadline) {
      status = jdbc.queryForObject("select status from ingest_runs where id = ?", String.class, id);
      if (status.equals("FAILED") || status.equals("SUCCEEDED")) {
        break;
      }
      Thread.sleep(100);
    }
    assertThat(status).isEqualTo("SUCCEEDED");
  }
}
