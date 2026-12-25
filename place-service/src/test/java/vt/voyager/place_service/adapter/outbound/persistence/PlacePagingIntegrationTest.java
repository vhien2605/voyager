package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * TC-009: phân trang và thứ tự ổn định. Cần một DB chỉ có dữ liệu của test, nên dùng container
 * riêng (không chung với {@code ApiTestSupport}) và xoá seed trước khi chèn.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"eureka.client.enabled=false", "spring.datasource.hikari.minimum-idle=1"})
class PlacePagingIntegrationTest {

  @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  static {
    POSTGRES.start();
  }

  // Hai Place cùng tên: id nhỏ hơn phải luôn đứng trước.
  static final UUID TWIN_LOW = UUID.fromString("7e570000-0000-4000-8000-000000000e01");
  static final UUID TWIN_HIGH = UUID.fromString("7e570000-0000-4000-8000-000000000e02");

  @LocalServerPort int port;
  @Autowired JdbcTemplate jdbc;
  final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void onlyTestPlaces() {
    jdbc.update("delete from places");
    for (int i = 1; i <= 35; i++) {
      insert(UUID.randomUUID(), "Điểm %02d".formatted(i));
    }
    // Chèn id lớn trước để thứ tự chèn không trùng với thứ tự mong đợi.
    insert(TWIN_HIGH, "Trùng tên");
    insert(TWIN_LOW, "Trùng tên");
  }

  @Test
  void pagesSplitTheTotalAndBeyondTheEndIsEmpty() {
    String first = get("/api/places?size=20&page=0");
    String second = get("/api/places?size=20&page=1");
    String beyond = get("/api/places?page=999");

    assertThat(JsonPath.<Integer>read(first, "$.total")).isEqualTo(37);
    assertThat(JsonPath.<List<Object>>read(first, "$.items")).hasSize(20);
    assertThat(JsonPath.<List<Object>>read(second, "$.items")).hasSize(17);
    assertThat(JsonPath.<Integer>read(second, "$.page")).isEqualTo(1);
    assertThat(JsonPath.<List<Object>>read(beyond, "$.items")).isEmpty();
    assertThat(JsonPath.<Integer>read(beyond, "$.total")).isEqualTo(37);
  }

  @Test
  void orderIsByNameThenIdAndRepeatable() {
    List<String> names = new ArrayList<>();
    List<String> ids = new ArrayList<>();
    for (int page = 0; page < 2; page++) {
      String body = get("/api/places?size=20&page=" + page);
      names.addAll(JsonPath.read(body, "$.items[*].name"));
      ids.addAll(JsonPath.read(body, "$.items[*].id"));
    }

    List<String> expected = new ArrayList<>();
    for (int i = 1; i <= 35; i++) {
      expected.add("Điểm %02d".formatted(i));
    }
    expected.add("Trùng tên");
    expected.add("Trùng tên");
    assertThat(names).containsExactlyElementsOf(expected);
    assertThat(ids.subList(35, 37)).containsExactly(TWIN_LOW.toString(), TWIN_HIGH.toString());

    List<String> again = new ArrayList<>();
    for (int page = 0; page < 2; page++) {
      again.addAll(JsonPath.read(get("/api/places?size=20&page=" + page), "$.items[*].id"));
    }
    assertThat(again).isEqualTo(ids);
  }

  private void insert(UUID id, String name) {
    jdbc.update(
        "insert into places(id, name, description, area, address, data_updated_on)"
            + " values (?, ?, 'Mô tả thử', 'DA_NANG', 'Địa chỉ thử', date '2026-12-25')",
        id,
        name);
    jdbc.update("insert into place_category_links(place_id, category) values (?, 'CAFE')", id);
  }

  private String get(String pathAndQuery) {
    try {
      var response =
          http.send(
              HttpRequest.newBuilder(URI.create("http://localhost:" + port + pathAndQuery))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(response.statusCode()).as(pathAndQuery).isEqualTo(200);
      return response.body();
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
