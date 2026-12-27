package vt.voyager.trip_service.adapter;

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
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * API thật qua HTTP, PostgreSQL thật; place-service là bản giả trên 127.0.0.1. Token do test tự
 * ký. Một context chung cho mọi lớp con.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      // Job vòng đời gọi tay trong test, theo Clock cố định (TC-005).
      "voyager.lifecycle.enabled=false",
      // Job làm mới Place Snapshot cũng gọi tay (TC-016).
      "voyager.place-refresh.enabled=false",
      "voyager.keycloak.client-secret=test-secret",
      "spring.datasource.hikari.minimum-idle=1",
      "spring.datasource.hikari.idle-timeout=10000"
    })
@Import(ApiTestSupport.TestKeys.class)
public abstract class ApiTestSupport {
  static final String ISSUER = "http://localhost:8180/realms/voyager";
  static final RSAKey KEY = key();
  static final RSAKey OTHER_KEY = key();

  @ServiceConnection
  public static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  public static final FakePlaceService PLACES = new FakePlaceService();
  public static final MutableClock CLOCK = new MutableClock();
  public static final FakeOsrm OSRM = new FakeOsrm();
  public static final FakeUserService USERS = new FakeUserService();
  public static final FakeKeycloakToken TOKENS = new FakeKeycloakToken();

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void services(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.cloud.discovery.client.simple.instances.place-service[0].uri", PLACES::url);
    registry.add("voyager.routing.osrm-url", OSRM::url);
    registry.add("spring.cloud.discovery.client.simple.instances.user-service[0].uri", USERS::url);
    registry.add("voyager.keycloak.base-url", TOKENS::url);
    registry.add("voyager.keycloak.client-secret", () -> "test-secret");
  }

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
      var decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEY.toPublicKey()).build();
      decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
      return decoder;
    }
  }

  @LocalServerPort protected int port;
  @Autowired protected JdbcTemplate jdbc;
  @Autowired private vt.voyager.trip_service.adapter.outbound.client.FallbackRoutePlanner routes;
  protected final JsonMapper json = JsonMapper.builder().build();
  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void resetFakes() {
    PLACES.reset();
    CLOCK.reset();
    OSRM.reset();
    USERS.reset();
    TOKENS.reset();
    routes.closeCircuit();
  }

  /** Một User đăng nhập: id và token của người đó. */
  public record Person(UUID id, String token) {}

  public static Person person() {
    var id = UUID.randomUUID();
    return new Person(id, token(id, KEY, List.of("USER")));
  }

  public static String token(UUID user, RSAKey key, List<String> roles) {
    Instant now = Instant.now();
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .subject(user.toString())
            .claim("realm_access", Map.of("roles", roles))
            .issueTime(Date.from(now.minusSeconds(60)))
            .expirationTime(Date.from(now.plusSeconds(3600)))
            .build();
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

  protected HttpResponse<String> call(String method, String path, Person who) {
    return send(method, path, who == null ? null : who.token(), null, null);
  }

  protected HttpResponse<String> call(String method, String path, Person who, String body) {
    return send(method, path, who == null ? null : who.token(), body, null);
  }

  protected HttpResponse<String> call(
      String method, String path, Person who, String body, String ifMatch) {
    return send(method, path, who == null ? null : who.token(), body, ifMatch);
  }

  protected HttpResponse<String> send(
      String method, String path, String token, String body, String ifMatch) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .timeout(Duration.ofSeconds(30))
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (body != null) {
      request.header("Content-Type", "application/json");
    }
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    if (ifMatch != null) {
      request.header("If-Match", ifMatch);
    }
    try {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  protected JsonNode body(HttpResponse<String> response) {
    return json.readTree(response.body());
  }

  protected String code(HttpResponse<String> response) {
    return body(response).path("code").asString("");
  }

  /** Tạo Trip qua API, trả id. */
  protected UUID createTrip(Person owner, String body) {
    var response = call("POST", "/api/trips", owner, body);
    if (response.statusCode() != 201) {
      throw new AssertionError("tạo Trip: " + response.statusCode() + " " + response.body());
    }
    return UUID.fromString(body(response).path("id").asString());
  }

  protected UUID createTrip(Person owner) {
    return createTrip(owner, "{\"name\":\"Chuyến thử\"}");
  }

  protected long revision(UUID tripId) {
    return jdbc.queryForObject("select revision from trips where id = ?", Long.class, tripId);
  }

  /** Thêm thành viên thẳng vào DB; mời và chấp nhận qua API có ở STORY-008. */
  protected void addMember(UUID tripId, Person who, String role) {
    jdbc.update(
        "insert into trip_members (trip_id, user_id, role, joined_at) values (?, ?, ?, now())",
        tripId,
        who.id(),
        role);
  }

  /** Đặt trạng thái thẳng trong DB, như job hay các lần chuyển trước đã làm. */
  protected void setStatus(UUID tripId, String status) {
    jdbc.update("update trips set status = ? where id = ?", status, tripId);
  }

  /** Activity tự do; {@code dayIndex} null là Unscheduled. API Activity có ở STORY-003. */
  protected void addActivity(UUID tripId, Integer dayIndex) {
    jdbc.update(
        """
        insert into itinerary_activities (id, trip_id, day_index, position, kind, title)
        values (?, ?, ?, (select count(*) from itinerary_activities where trip_id = ?
          and day_key = coalesce(?, 0)), 'CUSTOM', 'Ăn trưa')
        """,
        UUID.randomUUID(),
        tripId,
        dayIndex,
        tripId,
        dayIndex);
  }

  protected String etag(HttpResponse<String> response) {
    return response.headers().firstValue("ETag").orElse(null);
  }

  protected int countTripsOf(Person who) {
    return jdbc.queryForObject(
        "select count(*) from trip_members where user_id = ?", Integer.class, who.id());
  }
}
