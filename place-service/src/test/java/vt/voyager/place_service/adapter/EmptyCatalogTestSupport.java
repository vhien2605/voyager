package vt.voyager.place_service.adapter;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * HTTP thật trên một DB chỉ chứa dữ liệu của test (TC-008, TC-009): container riêng, xoá seed
 * trước mỗi test. {@link #clock} là {@code Clock} của service, đặt lại được.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      "spring.datasource.hikari.minimum-idle=1",
      "voyager.photos.import.enabled=false",
      "voyager.storage.initialize=false"
    })
@Import(EmptyCatalogTestSupport.ClockConfig.class)
public abstract class EmptyCatalogTestSupport {

  @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  static {
    POSTGRES.start();
  }

  @LocalServerPort protected int port;
  @Autowired protected JdbcTemplate jdbc;
  @Autowired protected SettableClock clock;
  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void emptyCatalog() {
    jdbc.update("delete from places");
  }

  protected void insertPlace(UUID id, String name) {
    jdbc.update(
        "insert into places(id, name, description, area, address, data_updated_on)"
            + " values (?, ?, 'Mô tả thử', 'DA_NANG', 'Địa chỉ thử', date '2026-12-25')",
        id,
        name);
    jdbc.update("insert into place_category_links(place_id, category) values (?, 'CAFE')", id);
  }

  protected String get(String pathAndQuery) {
    try {
      var response =
          http.send(
              HttpRequest.newBuilder(URI.create("http://localhost:" + port + pathAndQuery))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() != 200) {
        throw new AssertionError(pathAndQuery + " → " + response.statusCode() + " " + response.body());
      }
      return response.body();
    } catch (IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  /** Đồng hồ test: mặc định là thời điểm thật, test đặt lại bằng {@link #set}. */
  public static final class SettableClock extends Clock {
    private volatile Instant now = Instant.now();

    public void set(Instant instant) {
      now = instant;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  @TestConfiguration
  static class ClockConfig {
    @Bean
    @Primary
    SettableClock settableClock() {
      return new SettableClock();
    }
  }
}
