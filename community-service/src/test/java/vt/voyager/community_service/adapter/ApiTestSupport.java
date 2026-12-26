package vt.voyager.community_service.adapter;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Optional;
import java.util.UUID;
import javax.net.ssl.SSLSession;
import vt.voyager.community_service.adapter.inbound.facade.PublishingFacade;
import org.junit.jupiter.api.AfterEach;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/**
 * API thật, PostgreSQL, Redis và RabbitMQ thật; user-service và máy chủ cấp token là bản giả. Một
 * context chung cho mọi lớp con.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      "voyager.keycloak.client-secret=test-secret",
      // Ngắn để test thấy event lỗi được thử lại.
      "voyager.social-events.retry.delay=500ms",
      "voyager.media-result.retry.delay=500ms",
      "voyager.media-link.secret=" + HttpTestSupport.LINK_SECRET
    })
@Import(HttpTestSupport.TestKeys.class)
abstract class ApiTestSupport extends HttpTestSupport {

  @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static final GenericContainer<?> RUSTFS = Rustfs.container();

  static final FakeUserService USERS = new FakeUserService();

  static final FakeRecommendService RECOMMEND = new FakeRecommendService();

  static {
    Startables.deepStart(POSTGRES, REDIS, RABBIT, RUSTFS).join();
    Rustfs.createBuckets(RUSTFS);
  }

  @DynamicPropertySource
  static void userService(DynamicPropertyRegistry registry) {
    registry.add("voyager.keycloak.base-url", USERS::url);
    registry.add("voyager.storage.endpoint", () -> Rustfs.url(RUSTFS));
    registry.add("voyager.storage.access-key", () -> Rustfs.ACCESS_KEY);
    registry.add("voyager.storage.secret-key", () -> Rustfs.SECRET_KEY);
    registry.add("spring.cloud.discovery.client.simple.instances.user-service[0].uri", USERS::url);
    registry.add(
        "spring.cloud.discovery.client.simple.instances.recommend-service[0].uri", RECOMMEND::url);
  }

  @Autowired StringRedisTemplate redis;
  @Autowired RabbitTemplate rabbit;
  @Autowired PublishingFacade publishingAnswers;

  /**
   * Bài mới và bản sửa phải chờ chỉ mục tìm kiếm (N28, N30). Với các test không nói về việc chờ, lớp
   * này đóng vai recommend-service trả "xong" ngay rồi đọc lại bài như người đăng thấy.
   */
  boolean indexAnswers = true;

  @Override
  HttpResponse<String> send(String method, String path, String token, String body) {
    var response = super.send(method, path, token, body);
    boolean writesAPost =
        method.equals("POST") && path.equals("/api/posts")
            || method.equals("PUT") && path.matches("/api/posts/[0-9a-f-]{36}");
    if (!indexAnswers || !writesAPost || response.statusCode() > 201) {
      return response;
    }
    var post = json.readTree(response.body());
    var state = post.path("publishing").path("state").asString("");
    if (!state.equals("PUBLISHING") && !state.equals("SAVING")) {
      return response;
    }
    var id = UUID.fromString(post.path("id").asString());
    var waiting =
        jdbc.queryForList(
            "select version from post_publishings where post_id = ? and state = 'WAITING'",
            Long.class,
            id);
    waiting.forEach(version -> publishingAnswers.answer(id, version, true));
    var now = super.send("GET", "/api/posts/" + id, token, null).body();
    return new Answer(response, now);
  }

  /** Câu trả lời ban đầu (mã, header) với thân đọc lại sau khi bài đã vào chỉ mục. */
  private record Answer(HttpResponse<String> first, String body) implements HttpResponse<String> {
    @Override
    public int statusCode() {
      return first.statusCode();
    }

    @Override
    public HttpRequest request() {
      return first.request();
    }

    @Override
    public Optional<HttpResponse<String>> previousResponse() {
      return first.previousResponse();
    }

    @Override
    public HttpHeaders headers() {
      return first.headers();
    }

    @Override
    public Optional<SSLSession> sslSession() {
      return first.sslSession();
    }

    @Override
    public URI uri() {
      return first.uri();
    }

    @Override
    public HttpClient.Version version() {
      return first.version();
    }
  }

  @AfterEach
  void restore() {
    USERS.recover();
    RECOMMEND.recover();
    CLOCK.reset();
  }

  /** Hai người là bạn, có tên trong user-service. */
  Pair friends() {
    var a = member();
    var b = member();
    USERS.befriend(a.id(), b.id());
    USERS.name(a.id(), "An");
    USERS.name(b.id(), "Bình");
    return new Pair(a, b);
  }

  record Pair(Member a, Member b) {}

  void publish(String routingKey, String payload) {
    String envelope =
        ("{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,"
                + "\"occurredAt\":\"2026-12-24T00:00:00Z\",\"payload\":%s}")
            .formatted(UUID.randomUUID(), routingKey, payload);
    rabbit.send("voyager.user", routingKey, MessageBuilder.withBody(envelope.getBytes()).build());
  }

  void publishBlocked(Member blocker, Member blocked) {
    publish(
        "social.user.blocked",
        "{\"blockerId\":\"%s\",\"blockedId\":\"%s\"}".formatted(blocker.id(), blocked.id()));
  }

  void publishRemoved(Member one, Member other) {
    publish(
        "social.friend.removed",
        "{\"userA\":\"%s\",\"userB\":\"%s\"}".formatted(one.id(), other.id()));
  }

  long ready(String queue) {
    var info = rabbit.execute(channel -> channel.queueDeclarePassive(queue));
    return info.getMessageCount();
  }
}
