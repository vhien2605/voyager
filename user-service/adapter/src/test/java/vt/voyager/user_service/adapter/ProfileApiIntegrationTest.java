package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** TC-007, TC-008: hồ sơ của chính mình, qua HTTP thật và PostgreSQL thật. */
@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "eureka.client.enabled=false")
@Import(ProfileApiIntegrationTest.TestKeys.class)
class ProfileApiIntegrationTest {

  static final String ISSUER = "http://localhost:8180/realms/voyager";
  static final RSAKey KEY = key();
  static final RSAKey OTHER_KEY = key();

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  @TestConfiguration
  static class TestKeys {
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
  @Autowired JdbcTemplate jdbc;
  final HttpClient http = HttpClient.newHttpClient();

  @Test
  void firstCallCreatesProfileWithDefaultsAndAllConsentsOn() {
    UUID user = UUID.randomUUID();

    HttpResponse<String> response = getMe(token(user, KEY, List.of("USER"), 300));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body())
        .contains("\"userId\":\"" + user + "\"")
        .contains("\"email\":\"" + user + "@example.test\"")
        .contains("\"displayName\":\"Nguyen An\"")
        .contains("\"language\":\"vi\"")
        .contains("\"currency\":\"VND\"")
        .contains("\"profile\":true", "\"interests\":true", "\"budget\":true", "\"activity\":true");
  }

  @Test
  void concurrentFirstCallsCreateExactlyOneProfile() throws Exception {
    UUID user = UUID.randomUUID();
    String token = token(user, KEY, List.of("USER"), 300);

    try (var pool = Executors.newFixedThreadPool(10)) {
      var calls = IntStream.range(0, 10).mapToObj(i -> pool.submit(() -> getMe(token))).toList();
      for (var call : calls) {
        assertThat(call.get().statusCode()).isEqualTo(200);
      }
    }

    assertThat(count("users", user)).isEqualTo(1);
    assertThat(count("ai_consents", user)).isEqualTo(4);
  }

  @Test
  void rejectsMissingExpiredAndForgedTokensWithoutCreatingData() {
    UUID user = UUID.randomUUID();

    HttpResponse<String> anonymous = getMe(null);
    assertThat(anonymous.statusCode()).isEqualTo(401);
    assertThat(anonymous.body()).contains("\"code\":\"UNAUTHENTICATED\"");
    assertThat(getMe(token(user, KEY, List.of("USER"), -3600)).statusCode()).isEqualTo(401);
    assertThat(getMe(token(user, OTHER_KEY, List.of("USER"), 300)).statusCode()).isEqualTo(401);
    assertThat(count("users", user)).isZero();
  }

  @Test
  void rejectsTokenWithoutUserRole() {
    UUID user = UUID.randomUUID();

    HttpResponse<String> response = getMe(token(user, KEY, List.of(), 300));
    assertThat(response.statusCode()).isEqualTo(403);
    assertThat(response.body()).contains("\"code\":\"FORBIDDEN\"");
    assertThat(count("users", user)).isZero();
  }

  @Test
  void refusesASecondAccountWithAnEmailThatIsAlreadyUsed() {
    UUID owner = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    String email = owner + "@example.test";
    getMe(token(owner, email, KEY, List.of("USER"), 300));

    HttpResponse<String> response = getMe(token(other, email, KEY, List.of("USER"), 300));

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(response.body()).contains("\"code\":\"EMAIL_ALREADY_USED\"");
    assertThat(count("users", other)).isZero();
  }

  private int count(String table, UUID user) {
    return jdbc.queryForObject(
        "select count(*) from " + table + " where user_id = ?", Integer.class, user);
  }

  private HttpResponse<String> getMe(String token) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/users/me"));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    try {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String token(UUID user, RSAKey key, List<String> roles, int ttlSeconds) {
    return token(user, user + "@example.test", key, roles, ttlSeconds);
  }

  private static String token(
      UUID user, String email, RSAKey key, List<String> roles, int ttlSeconds) {
    Instant now = Instant.now();
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .subject(user.toString())
            .claim("email", email)
            .claim("name", "Nguyen An")
            .claim("realm_access", Map.of("roles", roles))
            .issueTime(Date.from(now.minusSeconds(7200)))
            .expirationTime(Date.from(now.plusSeconds(ttlSeconds)))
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
}
