package vt.voyager.place_service.adapter;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import vt.voyager.place_service.adapter.inbound.facade.IngestFacade;
import vt.voyager.place_service.ingest.fixture.DanangMiniFixture;

/**
 * Nạp fixture thật qua HTTP và worker thật (TC-007, TC-011…TC-015). Container riêng; mỗi test chạy
 * trên DB dựng lại từ migration và seed, vì nạp dữ liệu làm thay đổi Place seed.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      "voyager.photos.import.enabled=false",
      "voyager.storage.initialize=false",
      "voyager.ingest.enabled=false",
      "voyager.ingest.admin-token=  " + IngestTestSupport.TOKEN + " ",
      "spring.flyway.clean-disabled=false",
      "spring.datasource.hikari.minimum-idle=1"
    })
public abstract class IngestTestSupport {
  /** 40 ký tự; cấu hình kèm khoảng trắng hai đầu để kiểm việc trim (EC-013). */
  public static final String TOKEN = "test-ingest-token-0123456789abcdefghijkl";

  public static final Path FIXTURE = Path.of("target", "ingest-it", "danang-mini.osm.pbf");

  @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void fixture(DynamicPropertyRegistry registry) throws IOException {
    DanangMiniFixture.write(FIXTURE);
    registry.add("voyager.ingest.source-file", () -> FIXTURE.toAbsolutePath().toString());
  }

  @LocalServerPort protected int port;
  @Autowired protected JdbcTemplate jdbc;
  @Autowired protected IngestFacade ingest;
  @Autowired private Flyway flyway;
  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void freshDatabase() {
    flyway.clean();
    flyway.migrate();
  }

  protected static String seed(String tail) {
    return "3f6c1a52-0d1e-4c52-9a51-6b1d2e7a" + tail;
  }

  /** Kích hoạt một run cho Đà Nẵng và chạy worker tới khi xong. */
  protected UUID ingestDaNang() {
    var response = post("/internal/ingest-runs", "{\"province\":\"DA_NANG\"}", TOKEN);
    if (response.statusCode() != 202) {
      throw new AssertionError(response.statusCode() + " " + response.body());
    }
    String location = response.headers().firstValue("Location").orElseThrow();
    UUID id = UUID.fromString(location.substring(location.lastIndexOf('/') + 1));
    if (!ingest.runOnce()) {
      throw new AssertionError("Worker không nhận run");
    }
    return id;
  }

  protected HttpResponse<String> get(String path, String token) {
    var builder = HttpRequest.newBuilder(uri(path)).GET();
    if (token != null) {
      builder.header("X-Internal-Token", token);
    }
    return send(builder.build());
  }

  protected HttpResponse<String> get(String path) {
    return get(path, null);
  }

  protected HttpResponse<String> post(String path, String json, String token) {
    var builder =
        HttpRequest.newBuilder(uri(path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json));
    if (token != null) {
      builder.header("X-Internal-Token", token);
    }
    return send(builder.build());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }

  private HttpResponse<String> send(HttpRequest request) {
    try {
      return http.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
