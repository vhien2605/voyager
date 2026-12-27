package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** trip-core TC-022 bước 3: route của trip-service đứng trước /api/** của user-service. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "eureka.client.enabled=false")
@Import(ApiGatewayApplicationTests.TestKeys.class)
class TripRouteTests {
  static final List<String> TRIP_CALLS = new CopyOnWriteArrayList<>();
  static final List<String> PLACE_CALLS = new CopyOnWriteArrayList<>();
  static final List<String> USER_CALLS = new CopyOnWriteArrayList<>();
  static final HttpServer TRIPS = downstream(TRIP_CALLS);
  static final HttpServer PLACES = downstream(PLACE_CALLS);
  static final HttpServer USERS = downstream(USER_CALLS);

  @DynamicPropertySource
  static void instances(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.cloud.discovery.client.simple.instances.trip-service[0].uri",
        () -> "http://localhost:" + TRIPS.getAddress().getPort());
    registry.add(
        "spring.cloud.discovery.client.simple.instances.place-service[0].uri",
        () -> "http://localhost:" + PLACES.getAddress().getPort());
    registry.add(
        "spring.cloud.discovery.client.simple.instances.user-service[0].uri",
        () -> "http://localhost:" + USERS.getAddress().getPort());
    registry.add("spring.data.redis.host", () -> ApiGatewayApplicationTests.REDIS.getHost());
    registry.add(
        "spring.data.redis.port", () -> ApiGatewayApplicationTests.REDIS.getMappedPort(6379));
  }

  @LocalServerPort int port;

  @BeforeEach
  void clear() {
    TRIP_CALLS.clear();
    PLACE_CALLS.clear();
    USER_CALLS.clear();
  }

  @Test
  void tripPathsGoToTripServiceWithTheToken() throws Exception {
    String bearer = "Bearer " + ApiGatewayApplicationTests.token();
    var paths =
        List.of(
            "GET /api/trips",
            "POST /api/trips",
            "GET /api/trips/x",
            "PATCH /api/trips/x/itinerary/activities/y",
            "GET /api/trip-invitations",
            "POST /api/trip-invitations/z/accept");
    for (String line : paths) {
      String[] parts = line.split(" ");
      assertThat(send(parts[0], parts[1], bearer).statusCode()).as(line).isEqualTo(200);
    }
    assertThat(TRIP_CALLS).hasSize(paths.size());
    assertThat(TRIP_CALLS).allSatisfy(call -> assertThat(call).endsWith(bearer));
    assertThat(USER_CALLS).isEmpty();
  }

  @Test
  void neighboursKeepTheirRoutes() throws Exception {
    String bearer = "Bearer " + ApiGatewayApplicationTests.token();
    assertThat(send("GET", "/api/places/regions", null).statusCode()).isEqualTo(200);
    assertThat(send("GET", "/api/users/me", bearer).statusCode()).isEqualTo(200);
    assertThat(send("GET", "/api/tripsX", bearer).statusCode()).isEqualTo(200);
    assertThat(PLACE_CALLS).containsExactly("GET /api/places/regions null");
    assertThat(USER_CALLS).containsExactly("GET /api/users/me " + bearer, "GET /api/tripsX " + bearer);
    assertThat(TRIP_CALLS).isEmpty();
  }

  /** ADR-028: trang web (origin khác cổng) sửa Trip bằng PATCH kèm If-Match và đọc ETag. */
  @Test
  void theWebAppMayPatchWithIfMatchAndReadTheEtag() throws Exception {
    var preflight =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/trips/x"))
                    .header("Origin", "http://localhost:5173")
                    .header("Access-Control-Request-Method", "PATCH")
                    .header("Access-Control-Request-Headers", "authorization,content-type,if-match")
                    .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    assertThat(preflight.statusCode()).isEqualTo(200);
    assertThat(preflight.headers().firstValue("Access-Control-Allow-Methods").orElse(""))
        .contains("PATCH");
    assertThat(preflight.headers().firstValue("Access-Control-Allow-Headers").orElse("").toLowerCase())
        .contains("if-match");

    var patch =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/trips/x"))
                    .header("Origin", "http://localhost:5173")
                    .header("Authorization", "Bearer " + ApiGatewayApplicationTests.token())
                    .header("If-Match", "\"6\"")
                    .method("PATCH", HttpRequest.BodyPublishers.noBody())
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    assertThat(patch.statusCode()).isEqualTo(200);
    assertThat(TRIP_CALLS).contains("If-Match \"6\"");
    assertThat(patch.headers().firstValue("Access-Control-Expose-Headers").orElse(""))
        .containsIgnoringCase("ETag");
  }

  @Test
  void tripsNeedAToken() throws Exception {
    assertThat(send("GET", "/api/trips", null).statusCode()).isEqualTo(401);
    assertThat(send("GET", "/api/trip-invitations", null).statusCode()).isEqualTo(401);
    assertThat(TRIP_CALLS).isEmpty();
  }

  private HttpResponse<String> send(String method, String rawPath, String authorization)
      throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + rawPath))
            .method(method, HttpRequest.BodyPublishers.noBody());
    if (authorization != null) {
      request.header("Authorization", authorization);
    }
    return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static HttpServer downstream(List<String> calls) {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            calls.add(
                exchange.getRequestMethod()
                    + " "
                    + exchange.getRequestURI().getRawPath()
                    + " "
                    + exchange.getRequestHeaders().getFirst("Authorization"));
            String ifMatch = exchange.getRequestHeaders().getFirst("If-Match");
            if (ifMatch != null) {
              calls.add("If-Match " + ifMatch);
            }
            exchange.getResponseHeaders().add("ETag", "\"7\"");
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
