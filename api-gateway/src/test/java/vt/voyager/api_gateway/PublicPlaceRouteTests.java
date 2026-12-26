package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** TC-029, TC-030, TC-031: GET Place công khai, token bị bỏ; mọi đường khác giữ luật cũ. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "eureka.client.enabled=false")
@Import(ApiGatewayApplicationTests.TestKeys.class)
class PublicPlaceRouteTests {

  /** Mỗi phần tử: "METHOD rawPath?query Authorization". */
  static final List<String> PLACE_CALLS = new CopyOnWriteArrayList<>();
  static final List<String> USER_CALLS = new CopyOnWriteArrayList<>();
  static final HttpServer PLACES = downstream(PLACE_CALLS);
  static final HttpServer USERS = downstream(USER_CALLS);
  static final String PLACE_ID = "3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101";

  @DynamicPropertySource
  static void instances(DynamicPropertyRegistry registry) {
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
  @Autowired ReactiveStringRedisTemplate redis;

  @BeforeEach
  void clear() {
    PLACE_CALLS.clear();
    USER_CALLS.clear();
  }

  @Test
  void placeReadsArePublicAndNeverCarryTheToken() throws Exception {
    String revokedSid = UUID.randomUUID().toString();
    redis.opsForValue().set("revoked:sid:" + revokedSid, "1").block();
    var headers =
        new String[] {
          null,
          "Bearer " + ApiGatewayApplicationTests.token(),
          "Bearer " + token(revokedSid, 300),
          "Bearer " + token(UUID.randomUUID().toString(), -60),
          "Bearer abc"
        };
    var paths =
        List.of(
            "/api/places?q=h%E1%BB%99i%20an&category=CAFE&page=0",
            "/api/places/" + PLACE_ID,
            "/api/places/filters");

    for (String header : headers) {
      for (String path : paths) {
        var response = send("GET", path, header);

        assertThat(response.statusCode()).as(header + " " + path).isEqualTo(200);
      }
    }

    assertThat(PLACE_CALLS).hasSize(headers.length * paths.size());
    assertThat(PLACE_CALLS).allSatisfy(call -> assertThat(call).startsWith("GET ").endsWith(" null"));
    assertThat(PLACE_CALLS)
        .contains("GET " + paths.get(0) + " null", "GET " + paths.get(1) + " null");
    assertThat(USER_CALLS).isEmpty();
  }

  @Test
  void theReadResponseCarriesCorsForTheWebApp() throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/places/" + PLACE_ID))
            .header("Origin", "http://localhost:5173")
            .GET()
            .build();

    var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Access-Control-Allow-Origin"))
        .contains("http://localhost:5173");
  }

  @Test
  void everythingElseStillNeedsAToken() throws Exception {
    var requests =
        List.of(
            "POST /api/places",
            "PUT /api/places/x",
            "DELETE /api/places/" + PLACE_ID,
            "PATCH /api/places",
            "GET /api/placesX",
            "GET /api/Places",
            "GET /api/places/../users/me",
            "GET /api/places%2F..%2Fusers/me",
            "GET /api/users/me",
            "GET /api/notifications");

    for (String line : requests) {
      String[] parts = line.split(" ");
      int status = send(parts[0], parts[1], null).statusCode();

      assertThat(status).as(line).isIn(400, 401);
    }

    assertThat(USER_CALLS).isEmpty();
    assertThat(PLACE_CALLS).isEmpty();
  }

  @Test
  void routesGoToTheRightServiceAndOnlyUsersKeepTheToken() throws Exception {
    String token = ApiGatewayApplicationTests.token();

    assertThat(send("GET", "/api/places", "Bearer " + token).statusCode()).isEqualTo(200);
    assertThat(send("GET", "/api/users/me", "Bearer " + token).statusCode()).isEqualTo(200);
    var write = send("POST", "/api/places", "Bearer " + token);

    assertThat(USER_CALLS).containsExactly("GET /api/users/me Bearer " + token);
    assertThat(PLACE_CALLS).containsExactly("GET /api/places null", "POST /api/places null");
    assertThat(write.statusCode()).isEqualTo(405);
  }

  /** place-ingest TC-016 (ADR-015): lệnh nội bộ của place-service không có route qua gateway. */
  @Test
  void internalCommandsAreNeverRouted() throws Exception {
    String token = "Bearer " + ApiGatewayApplicationTests.token();
    var requests =
        List.of(
            "GET /internal/ingest-runs/x",
            "POST /internal/ingest-runs",
            "GET /internal/odbl-export",
            "GET /api/places/../../internal/odbl-export");

    for (String line : requests) {
      String[] parts = line.split(" ");
      assertThat(send(parts[0], parts[1], null).statusCode()).as(line).isIn(400, 401);
      assertThat(send(parts[0], parts[1], token).statusCode()).as(line + " có JWT").isIn(400, 404);
    }

    assertThat(PLACE_CALLS).isEmpty();
    assertThat(USER_CALLS).isEmpty();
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

  /** Token ký bằng khoá test; {@code lifetimeSeconds} âm là token đã hết hạn. */
  private static String token(String sessionId, int lifetimeSeconds) throws Exception {
    var claims =
        new JWTClaimsSet.Builder()
            .subject(UUID.randomUUID().toString())
            .claim("sid", sessionId)
            .issueTime(Date.from(Instant.now().minusSeconds(600)))
            .expirationTime(Date.from(Instant.now().plusSeconds(lifetimeSeconds)))
            .build();
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
    jwt.sign(new RSASSASigner(ApiGatewayApplicationTests.KEY));
    return jwt.serialize();
  }

  /** Service giả: ghi method, đường dẫn thô kèm query và Authorization; ghi thì trả 405. */
  private static HttpServer downstream(List<String> calls) {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            var uri = exchange.getRequestURI();
            calls.add(
                exchange.getRequestMethod()
                    + " "
                    + uri.getRawPath()
                    + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery())
                    + " "
                    + exchange.getRequestHeaders().getFirst("Authorization"));
            int status = "GET".equals(exchange.getRequestMethod()) ? 200 : 405;
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
