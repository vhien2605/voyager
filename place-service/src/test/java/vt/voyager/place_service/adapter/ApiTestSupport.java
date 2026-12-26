package vt.voyager.place_service.adapter;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** HTTP thật tới place-service, PostgreSQL thật với Flyway và seed thật. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      // Không tải ảnh từ mạng ngoài và không tạo bucket trong test chung (TC-017…TC-021 bật riêng).
      "voyager.photos.import.enabled=false",
      "voyager.storage.initialize=false",
      "spring.datasource.hikari.minimum-idle=1",
      "spring.datasource.hikari.idle-timeout=10000"
    })
public abstract class ApiTestSupport {

  @ServiceConnection
  public static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  static {
    POSTGRES.start();
  }

  @LocalServerPort protected int port;
  @Autowired protected JdbcTemplate jdbc;
  private final HttpClient http = HttpClient.newHttpClient();

  protected HttpResponse<String> get(String pathAndQuery) {
    return send(HttpRequest.newBuilder(uri(pathAndQuery)).GET().build());
  }

  protected HttpResponse<String> send(String method, String pathAndQuery) {
    return send(
        HttpRequest.newBuilder(uri(pathAndQuery))
            .method(method, HttpRequest.BodyPublishers.noBody())
            .build());
  }

  private URI uri(String pathAndQuery) {
    return URI.create("http://localhost:" + port + pathAndQuery);
  }

  protected HttpResponse<String> send(HttpRequest request) {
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
