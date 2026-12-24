package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import vt.voyager.user_service.domain.port.TokenRevocationPort;
import vt.voyager.user_service.domain.value.UserId;

/** TC-003: đăng xuất và thu hồi chặn token cũ ngay ở request kế tiếp. */
class SessionRevocationIntegrationTest extends ApiTestSupport {

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  @Autowired StringRedisTemplate redis;
  @Autowired TokenRevocationPort revocations;

  @Test
  void logoutRejectsThatSessionFromTheNextRequestOnly() {
    UUID user = UUID.randomUUID();
    String first = sessionToken(user, "sid-" + UUID.randomUUID());
    String second = sessionToken(user, "sid-" + UUID.randomUUID());
    assertThat(call("GET", "/api/users/me", first).statusCode()).isEqualTo(200);

    assertThat(call("POST", "/api/users/me/logout", first).statusCode()).isEqualTo(204);

    var after = call("GET", "/api/users/me", first);
    assertThat(after.statusCode()).isEqualTo(401);
    assertThat(after.body()).contains("\"code\":\"UNAUTHENTICATED\"");
    assertThat(call("GET", "/api/users/me", second).statusCode()).isEqualTo(200);
  }

  @Test
  void theRevocationKeyOutlivesTheAccessTokenAndThenExpires() {
    String sid = "sid-" + UUID.randomUUID();

    call("POST", "/api/users/me/logout", sessionToken(UUID.randomUUID(), sid));

    assertThat(redis.getExpire("revoked:sid:" + sid)).isBetween(320L, 330L);
  }

  /** C-01: job đổi mật khẩu áp lại thay đổi cũ không được hạ mốc của lần thu hồi mới hơn. */
  @Test
  void anOlderRevocationNeverReplacesANewerOne() {
    UUID user = UUID.randomUUID();
    String token = sessionToken(user, "sid-" + UUID.randomUUID());

    revocations.revokeUser(new UserId(user), Instant.now());
    revocations.revokeUser(new UserId(user), Instant.now().minusSeconds(200));

    assertThat(call("GET", "/api/users/me", token).statusCode()).isEqualTo(401);
    assertThat(redis.getExpire("revoked:user:" + user)).isBetween(320L, 330L);
  }

  @Test
  void revokingAUserRejectsTokensIssuedBefore() {
    UUID user = UUID.randomUUID();
    String token = sessionToken(user, "sid-" + UUID.randomUUID());

    redis
        .opsForValue()
        .set("revoked:user:" + user, Instant.now().toString(), Duration.ofSeconds(330));

    assertThat(call("GET", "/api/users/me", token).statusCode()).isEqualTo(401);
  }
}
