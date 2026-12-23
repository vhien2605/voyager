package vt.voyager.notification_service.adapter;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * API thật, PostgreSQL, Redis và RabbitMQ thật; user-service và máy chủ cấp token là bản giả. Một
 * context chung cho mọi lớp con.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      "voyager.keycloak.client-secret=test-secret",
      // Ngắn để test thấy tab chết bị gỡ.
      "voyager.realtime.ping-interval=2s",
      // Ngắn để test thấy event lỗi được thử lại.
      "voyager.social-events.retry.delay=500ms",
      // Ngắn để test chỉnh giờ xong thấy kết quả ngay.
      "voyager.realtime.presence-interval=200ms"
    })
@Import(ApiTestSupport.TestKeys.class)
abstract class ApiTestSupport {

  static final String ISSUER = "http://localhost:8180/realms/voyager";
  static final RSAKey KEY = key();
  static final RSAKey OTHER_KEY = key();

  @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static final FakeUserService USERS = new FakeUserService();

  static {
    Startables.deepStart(POSTGRES, REDIS, RABBIT).join();
  }

  @DynamicPropertySource
  static void userService(DynamicPropertyRegistry registry) {
    registry.add("voyager.keycloak.base-url", USERS::url);
    registry.add(
        "spring.cloud.discovery.client.simple.instances.user-service[0].uri", USERS::url);
  }

  /** Giờ của service: chạy như thật, test chỉnh tiến lùi được. */
  static final MutableClock CLOCK = new MutableClock();

  @TestConfiguration
  static class TestKeys {
    @Bean
    @Primary
    Clock testClock() {
      return CLOCK;
    }

    @Bean
    @Primary
    JwtDecoder testJwtDecoder() throws JOSEException {
      NimbusJwtDecoder decoder =
          NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEY.toPublicKey()).build();
      decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
      return decoder;
    }
  }

  @LocalServerPort int port;
  final HttpClient http = HttpClient.newHttpClient();

  HttpResponse<String> call(String method, String path, String token) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(method, HttpRequest.BodyPublishers.noBody());
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    try {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  HttpResponse<String> send(String method, String path, String token, String json) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .method(method, HttpRequest.BodyPublishers.ofString(json));
    try {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  static String token(UUID user, RSAKey key, List<String> roles, int ttlSeconds) {
    return token(user, user + "@example.test", key, roles, ttlSeconds);
  }

  static String token(UUID user, String email, RSAKey key, List<String> roles, int ttlSeconds) {
    return sign(key, claims(user, email, roles, ttlSeconds).build());
  }

  /** Token của một phiên đăng nhập cụ thể (claim sid). */
  static String sessionToken(UUID user, String sessionId) {
    return sign(
        KEY,
        claims(user, user + "@example.test", List.of("USER"), 300).claim("sid", sessionId).build());
  }

  /** Token client credentials: không có role User, chỉ có scope. */
  static String serviceToken(String scope) {
    return sign(
        KEY,
        claims(UUID.randomUUID(), "ai@example.test", List.of(), 300)
            .claim("scope", scope)
            .build());
  }

  private static JWTClaimsSet.Builder claims(
      UUID user, String email, List<String> roles, int ttlSeconds) {
    Instant now = Instant.now();
    return new JWTClaimsSet.Builder()
        .issuer(ISSUER)
        .subject(user.toString())
        .claim("email", email)
        .claim("name", "Nguyen An")
        .claim("realm_access", Map.of("roles", roles))
        .issueTime(Date.from(now.minusSeconds(60)))
        .expirationTime(Date.from(now.plusSeconds(ttlSeconds)));
  }

  private static String sign(RSAKey key, JWTClaimsSet claims) {
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
    try {
      jwt.sign(new RSASSASigner(key));
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
    return jwt.serialize();
  }

  private static RSAKey key() {
    try {
      return new RSAKeyGenerator(2048).generate();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Chạy mọi việc cùng một thời điểm, trả kết quả theo thứ tự. */
  static <T> List<T> together(List<Callable<T>> tasks) throws Exception {
    var barrier = new CyclicBarrier(tasks.size());
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var running = new ArrayList<Future<T>>();
      for (var task : tasks) {
        running.add(
            pool.submit(
                () -> {
                  barrier.await();
                  return task.call();
                }));
      }
      var results = new ArrayList<T>();
      for (var future : running) {
        results.add(future.get());
      }
      return results;
    }
  }
}
