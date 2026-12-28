package vt.voyager.place_service.adapter;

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
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.PlaceCategory;

/**
 * API đánh giá qua HTTP, PostgreSQL và Redis thật. Database riêng: địa điểm thử không làm lệch tổng
 * số mà các test tìm kiếm so.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      "voyager.photos.import.enabled=false",
      "voyager.storage.initialize=false",
      "spring.datasource.hikari.minimum-idle=1",
      "spring.datasource.hikari.idle-timeout=10000"
    })
@Import(ReviewTestSupport.TestBeans.class)
abstract class ReviewTestSupport {
  static final String ISSUER = "http://localhost:8180/realms/voyager";
  static final RSAKey KEY = key();
  static final MutableClock CLOCK = new MutableClock();

  @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static final FakeUserService USERS = new FakeUserService();

  static {
    Startables.deepStart(POSTGRES, REDIS).join();
  }

  @DynamicPropertySource
  static void userService(DynamicPropertyRegistry registry) {
    registry.add("voyager.keycloak.base-url", USERS::url);
    registry.add("spring.cloud.discovery.client.simple.instances.user-service[0].uri", USERS::url);
  }

  @TestConfiguration
  static class TestBeans {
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

  /** Giờ thật cộng độ lệch do test chỉnh. */
  static final class MutableClock extends Clock {
    private volatile Duration offset = Duration.ZERO;

    void advance(Duration by) {
      offset = offset.plus(by);
    }

    @Override
    public Instant instant() {
      return Instant.now().plus(offset);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }

  @LocalServerPort int port;
  @Autowired JdbcTemplate jdbc;
  @Autowired StringRedisTemplate redis;
  final JsonMapper json = JsonMapper.builder().build();
  private final HttpClient http = HttpClient.newHttpClient();

  @AfterEach
  void resetClock() {
    CLOCK.offset = Duration.ZERO;
    USERS.reset();
  }

  record Member(UUID id, String token) {}

  static Member member() {
    var id = UUID.randomUUID();
    return new Member(id, token(id, KEY, List.of("USER"), 3600));
  }

  static String token(UUID user, RSAKey key, List<String> roles, int ttlSeconds) {
    var now = Instant.now();
    var claims =
        new JWTClaimsSet.Builder()
            .subject(user.toString())
            .issuer(ISSUER)
            .issueTime(Date.from(now.minusSeconds(120)))
            .expirationTime(Date.from(now.plusSeconds(ttlSeconds)))
            .claim("sid", UUID.randomUUID().toString())
            .claim("realm_access", Map.of("roles", roles))
            .build();
    try {
      var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
      jwt.sign(new RSASSASigner(key));
      return jwt.serialize();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  static RSAKey key() {
    try {
      return new RSAKeyGenerator(2048).generate();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Một địa điểm mới, chép cột bắt buộc từ seed, với đúng các loại đã cho. */
  UUID place(PlaceCategory... categories) {
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into places (id, name, description, area, province_code, destination_code, address,"
            + " data_updated_on) select ?, 'Nơi thử', description, area, province_code,"
            + " destination_code, address, data_updated_on from places limit 1",
        id);
    categorise(id, categories);
    return id;
  }

  void categorise(UUID place, PlaceCategory... categories) {
    jdbc.update("delete from place_category_links where place_id = ?", place);
    for (var category : categories) {
      jdbc.update(
          "insert into place_category_links (place_id, category) values (?, ?)",
          place,
          category.name());
    }
  }

  /** Thân của PUT khi chưa có version: số sao theo đúng thứ tự của bộ. */
  static Map<String, Object> content(CriteriaSet set, int... stars) {
    var scores = new LinkedHashMap<String, Object>();
    for (int i = 0; i < set.criteria().size(); i++) {
      scores.put(set.criteria().get(i).name(), stars.length == 1 ? stars[0] : stars[i]);
    }
    var body = new LinkedHashMap<String, Object>();
    body.put("scores", scores);
    body.put("comment", "Chỗ này đáng đi một lần");
    body.put("tags", List.of());
    body.put("visitedMonth", null);
    body.put("photoIds", List.of());
    body.put("aiAllowed", true);
    body.put("aiNoticeVersion", 1);
    return body;
  }

  static Map<String, Object> draft(UUID place, CriteriaSet set, int... stars) {
    var body = content(set, stars);
    body.put("reviewId", UUID.randomUUID().toString());
    body.put("placeId", place.toString());
    return body;
  }

  static Map<String, Object> edit(long version, CriteriaSet set, int... stars) {
    var body = content(set, stars);
    body.put("version", version);
    return body;
  }

  HttpResponse<String> call(String method, String path, String token) {
    return send(method, path, token, null);
  }

  HttpResponse<String> post(Member me, Map<String, Object> body) {
    return send("POST", "/api/reviews", me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> put(Member me, Object reviewId, Map<String, Object> body) {
    return send("PUT", "/api/reviews/" + reviewId, me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> delete(Member me, Object reviewId) {
    return call("DELETE", "/api/reviews/" + reviewId, me.token());
  }

  HttpResponse<String> vote(Member me, Object reviewId, String choice) {
    return send(
        "PUT",
        "/api/reviews/" + reviewId + "/vote",
        me.token(),
        json.writeValueAsString(Map.of("choice", choice)));
  }

  HttpResponse<String> unvote(Member me, Object reviewId) {
    return call("DELETE", "/api/reviews/" + reviewId + "/vote", me.token());
  }

  static Member staff(String role) {
    var id = UUID.randomUUID();
    return new Member(id, token(id, KEY, List.of("USER", role), 3600));
  }

  HttpResponse<String> remove(Member moderator, Object reviewId, long version) {
    return call(
        "DELETE", "/api/moderation/reviews/" + reviewId + "?version=" + version, moderator.token());
  }

  /** Số Có, Không đang lưu phải bằng số lượt đang hiện. */
  void assertVotesMatch(Object reviewId) {
    var stored =
        jdbc.queryForMap(
            "select helpful_yes, helpful_no from reviews where id = ?::uuid", reviewId.toString());
    var counted =
        jdbc.queryForMap(
            "select count(*) filter (where useful)::int as helpful_yes,"
                + " count(*) filter (where not useful)::int as helpful_no from review_helpful"
                + " where review_id = ?::uuid and not hidden",
            reviewId.toString());
    assertThat(stored).isEqualTo(counted);
  }

  HttpResponse<String> mine(Member me, UUID place) {
    return call("GET", "/api/reviews/mine?placeId=" + place, me.token());
  }

  HttpResponse<String> send(String method, String path, String token, String body) {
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
    try {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  JsonNode body(HttpResponse<String> response) {
    return json.readTree(response.body());
  }

  String code(HttpResponse<String> response) {
    return body(response).path("code").asString("");
  }

  /** "mã trạng thái mã lỗi", ví dụ "409 REVIEW_EXISTS". */
  String outcome(HttpResponse<String> response) {
    return response.body().isEmpty()
        ? String.valueOf(response.statusCode())
        : (response.statusCode() + " " + code(response)).strip();
  }

  int count(String sql, Object... args) {
    return jdbc.queryForObject(sql, Integer.class, args);
  }

  /** Cho mọi lời gọi xuất phát cùng lúc. */
  static <T> List<T> together(List<Callable<T>> calls) {
    var barrier = new CyclicBarrier(calls.size());
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      var futures = new ArrayList<Future<T>>();
      for (var call : calls) {
        futures.add(
            executor.submit(
                () -> {
                  barrier.await();
                  return call.call();
                }));
      }
      var results = new ArrayList<T>();
      for (var future : futures) {
        results.add(future.get());
      }
      return results;
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * Oracle của TC-003: tính lại từ đầu từ {@code reviews} và {@code review_scores}, không dùng mã
   * của ứng dụng, rồi so với điểm đang lưu và điểm API trả.
   */
  void assertRatingMatchesReviews(UUID place) {
    var expected =
        jdbc.queryForMap(
            "select count(*)::int as review_count, coalesce(sum(level), 0)::bigint as level_sum,"
                + " case when count(*) > 0 then round(sum(level) / (2.0 * count(*)))::int end"
                + " as shown_tenths,"
                + " case when count(*) > 0 then round((700 + sum(level)) / (10.0 + count(*)), 6) end"
                + " as rank from (select avg(s.stars) * 20 as level from reviews r"
                + " join review_scores s on s.review_id = r.id"
                + " where r.place_id = ? and not r.hidden group by r.id) x",
            place);
    var stored =
        jdbc.queryForList(
            "select review_count, level_sum, shown_tenths, round(rank, 6) as rank"
                + " from place_ratings where place_id = ?",
            place);
    int count = (int) expected.get("review_count");
    if (stored.isEmpty()) {
      assertThat(count).isZero();
    } else {
      assertThat(stored.getFirst().get("review_count")).isEqualTo(count);
      assertThat(((Number) stored.getFirst().get("level_sum")).longValue())
          .isEqualTo(((Number) expected.get("level_sum")).longValue());
      assertThat(stored.getFirst().get("shown_tenths")).isEqualTo(expected.get("shown_tenths"));
      if (count == 0) {
        assertThat(stored.getFirst().get("rank")).isNull();
      } else {
        assertThat((BigDecimal) stored.getFirst().get("rank"))
            .isEqualByComparingTo((BigDecimal) expected.get("rank"));
      }
    }
    assertThat(
            jdbc.queryForList(
                "select criterion || ' ' || score_count || ' ' || star_sum from"
                    + " place_criterion_ratings where place_id = ? order by criterion",
                String.class,
                place))
        .isEqualTo(
            jdbc.queryForList(
                "select s.criterion || ' ' || count(*) || ' ' || sum(s.stars) from review_scores s"
                    + " join reviews r on r.id = s.review_id where r.place_id = ? and not r.hidden"
                    + " group by s.criterion order by s.criterion",
                String.class,
                place));

    var shown = body(call("GET", "/api/places/" + place + "/rating", null));
    assertThat(shown.path("count").asInt()).isEqualTo(count);
    if (count == 0) {
      assertThat(shown.path("average").isNull()).isTrue();
    } else {
      assertThat(shown.path("average").decimalValue())
          .isEqualByComparingTo(
              BigDecimal.valueOf((int) expected.get("shown_tenths")).movePointLeft(1));
    }
  }
}
