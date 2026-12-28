package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.cloud.loadbalancer.cache.LoadBalancerCacheProperties;
import org.springframework.cloud.netflix.eureka.EurekaClientConfigBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;

/** TC-008 ở gateway: chỉ request có JWT hợp lệ mới tới được user-service. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "eureka.client.enabled=false")
@Import(ApiGatewayApplicationTests.TestKeys.class)
class ApiGatewayApplicationTests {

  static final List<String> POST_PATHS =
      List.of(
          "/api/feed",
          "/api/posts",
          "/api/posts/cards?ids=a",
          "/api/comments/1",
          "/api/hashtags/posts",
          "/api/hashtags/trending",
          "/api/search/posts",
          "/api/search/hashtags",
          "/api/moderation/posts/1",
          "/api/moderation/hashtags/hide");
  static final RSAKey KEY = key();
  static final HttpServer DOWNSTREAM = downstream();
  static final HttpServer NOTIFICATIONS = downstream();
  static final HttpServer COMMUNITY = downstream();
  static final HttpServer MESSAGING = downstream();
  static final HttpServer PLACES = downstream();

  @TestConfiguration
  static class TestKeys {
    @Bean
    @Primary
    ReactiveJwtDecoder testJwtDecoder() throws JOSEException {
      return NimbusReactiveJwtDecoder.withPublicKey((RSAPublicKey) KEY.toPublicKey()).build();
    }
  }

  @DynamicPropertySource
  static void userServiceInstance(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.cloud.discovery.client.simple.instances.user-service[0].uri",
        () -> "http://localhost:" + DOWNSTREAM.getAddress().getPort());
    registry.add(
        "spring.cloud.discovery.client.simple.instances.notification-service[0].uri",
        () -> "http://localhost:" + NOTIFICATIONS.getAddress().getPort());
    registry.add(
        "spring.cloud.discovery.client.simple.instances.community-service[0].uri",
        () -> "http://localhost:" + COMMUNITY.getAddress().getPort());
    registry.add(
        "spring.cloud.discovery.client.simple.instances.messaging-service[0].uri",
        () -> "http://localhost:" + MESSAGING.getAddress().getPort());
    registry.add(
        "spring.cloud.discovery.client.simple.instances.place-service[0].uri",
        () -> "http://localhost:" + PLACES.getAddress().getPort());
  }

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  @LocalServerPort int port;
  @Autowired ReactiveStringRedisTemplate redis;

  /** EC-007: gateway phải thấy instance mới đủ sớm để 1000 trình duyệt nối lại trong 60 giây. */
  @Test
  void learnsOfANewInstanceWithinSeconds(
      @Autowired Environment environment, @Autowired LoadBalancerCacheProperties cache) {
    // Eureka tắt trong test nên không có bean; bind cấu hình thật vào đúng lớp của Spring.
    var eureka =
        Binder.get(environment)
            .bind("eureka.client", Bindable.ofInstance(new EurekaClientConfigBean()))
            .get();

    assertThat(eureka.getRegistryFetchIntervalSeconds()).isEqualTo(5);
    assertThat(cache.getTtl()).isEqualTo(Duration.ofSeconds(5));
  }

  @Test
  void rejectsARevokedSessionAndAUsersOlderTokens() throws Exception {
    String sid = UUID.randomUUID().toString();
    String user = UUID.randomUUID().toString();
    String revokedSession = token(UUID.randomUUID().toString(), sid);
    String revokedUser = token(user, UUID.randomUUID().toString());
    redis.opsForValue().set("revoked:sid:" + sid, "1").block();
    redis.opsForValue().set("revoked:user:" + user, Instant.now().toString()).block();

    assertThat(get("/api/users/me", revokedSession).statusCode()).isEqualTo(401);
    assertThat(get("/api/users/me", revokedUser).statusCode()).isEqualTo(401);
  }

  @Test
  void forwardsAnAuthenticatedRequestWithItsTokenToUserService() throws Exception {
    String token = token();

    var response = get("/api/users/me", token);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).isEqualTo("/api/users/me Bearer " + token);
  }

  @Test
  void routesEveryApiPathToUserService() throws Exception {
    assertThat(get("/api/admin/users", token()).statusCode()).isEqualTo(200);
  }

  @Test
  void sendsBellRequestsToNotificationService() throws Exception {
    for (String path : List.of("/api/notifications", "/api/notifications/unread-count")) {
      assertThat(get(path, token()).headers().firstValue("X-Port"))
          .as(path)
          .contains(String.valueOf(NOTIFICATIONS.getAddress().getPort()));
    }
    assertThat(get("/api/users/me", token()).headers().firstValue("X-Port"))
        .contains(String.valueOf(DOWNSTREAM.getAddress().getPort()));
  }

  @Test
  void sendsPeopleSearchAndSearchHistoryToUserService() throws Exception {
    for (String path :
        List.of("/api/users/search", "/api/users/me/searches", "/api/users/me/searches/1")) {
      assertThat(get(path, token()).headers().firstValue("X-Port"))
          .as(path)
          .contains(String.valueOf(DOWNSTREAM.getAddress().getPort()));
      assertThat(get(path, null).statusCode()).as(path).isEqualTo(401);
    }
  }

  /** TC-018 (M20): đánh giá cần token và giữ token, khác đường đọc công khai của Place. */
  @Test
  void sendsReviewRequestsWithTheirTokenToPlaceService() throws Exception {
    String token = token();
    for (String path :
        List.of("/api/reviews", "/api/reviews/mine", "/api/reviews/1", "/api/moderation/reviews/1")) {
      var response = get(path, token);
      assertThat(response.headers().firstValue("X-Port"))
          .as(path)
          .contains(String.valueOf(PLACES.getAddress().getPort()));
      assertThat(response.body()).isEqualTo(path + " Bearer " + token);
      assertThat(get(path, null).statusCode()).as(path).isEqualTo(401);
    }
    assertThat(get("/api/moderation/posts/1", token).headers().firstValue("X-Port"))
        .contains(String.valueOf(COMMUNITY.getAddress().getPort()));
  }

  @Test
  void sendsConversationRequestsToMessagingService() throws Exception {
    for (String path : List.of("/api/conversations", "/api/conversations/direct")) {
      assertThat(get(path, token()).headers().firstValue("X-Port"))
          .as(path)
          .contains(String.valueOf(MESSAGING.getAddress().getPort()));
      assertThat(get(path, null).statusCode()).as(path).isEqualTo(401);
    }
  }

  @Test
  void sendsPostRequestsToCommunityService() throws Exception {
    for (String path : POST_PATHS) {
      assertThat(get(path, token()).headers().firstValue("X-Port"))
          .as(path)
          .contains(String.valueOf(COMMUNITY.getAddress().getPort()));
      assertThat(get(path, null).statusCode()).as(path).isEqualTo(401);
    }
  }

  /** TC-023: API nội bộ không có đường qua gateway. */
  @Test
  void internalApisAreNotReachable() throws Exception {
    for (String path :
        List.of(
            "/internal/users/summaries?ids=",
            "/internal/messages/lookup",
            "/internal/messages/changes",
            "/internal/conversations/removed",
            "/internal/search/messages",
            "/internal/posts/1/original",
            "/internal/posts/copies",
            "/internal/hashtags/activity",
            "/internal/search/posts",
            "/internal/search/hashtags",
            "/internal/search/trending",
            "/internal/recommendations/posts",
            "/internal/users/1/feed-profile",
            "/internal/users/locked")) {
      assertThat(get(path, token()).statusCode()).as(path).isEqualTo(404);
    }
  }

  @Test
  void rejectsARequestWithoutAValidToken() throws Exception {
    assertThat(get("/api/users/me", null).statusCode()).isEqualTo(401);
    assertThat(get("/api/users/me", "not-a-jwt").statusCode()).isEqualTo(401);
  }

  @Test
  void allowsTheBrowserPreflightFromTheWebApp() throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/users/me"))
            .header("Origin", "http://localhost:5173")
            .header("Access-Control-Request-Method", "GET")
            .header("Access-Control-Request-Headers", "authorization")
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .build();

    var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Access-Control-Allow-Origin"))
        .contains("http://localhost:5173");
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    return send(port, "GET", path, token);
  }

  static HttpResponse<String> send(int port, String method, String path, String token)
      throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(method, HttpRequest.BodyPublishers.noBody());
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  static String token() throws JOSEException {
    return token(UUID.randomUUID().toString(), UUID.randomUUID().toString());
  }

  private static String token(String subject, String sessionId) throws JOSEException {
    var claims =
        new JWTClaimsSet.Builder()
            .subject(subject)
            .claim("sid", sessionId)
            .issueTime(Date.from(Instant.now().minusSeconds(60)))
            .expirationTime(Date.from(Instant.now().plusSeconds(300)))
            .build();
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
    jwt.sign(new RSASSASigner(KEY));
    return jwt.serialize();
  }

  private static RSAKey key() {
    try {
      return new RSAKeyGenerator(2048).generate();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  private static HttpServer downstream() {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            byte[] body =
                (exchange.getRequestURI().getPath()
                        + " "
                        + exchange.getRequestHeaders().getFirst("Authorization"))
                    .getBytes();
            exchange
                .getResponseHeaders()
                .add("X-Port", String.valueOf(exchange.getLocalAddress().getPort()));
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
