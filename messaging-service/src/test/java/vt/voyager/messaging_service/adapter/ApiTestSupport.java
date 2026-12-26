package vt.voyager.messaging_service.adapter;

import org.junit.jupiter.api.BeforeEach;
import java.util.UUID;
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
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/**
 * API thật, MongoDB, Redis và RabbitMQ thật; các service khác và máy chủ cấp token là bản giả. Một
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
  static final MongoDBContainer MONGO = new MongoDBContainer("mongo:7").withReplicaSet();

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static final GenericContainer<?> RUSTFS = Rustfs.container();

  static final FakeUserService USERS = new FakeUserService();

  static {
    Startables.deepStart(MONGO, REDIS, RABBIT, RUSTFS).join();
    Rustfs.createBuckets(RUSTFS);
  }

  @DynamicPropertySource
  static void userService(DynamicPropertyRegistry registry) {
    registry.add("voyager.keycloak.base-url", USERS::url);
    registry.add("voyager.storage.endpoint", () -> Rustfs.url(RUSTFS));
    registry.add("voyager.storage.access-key", () -> Rustfs.ACCESS_KEY);
    registry.add("voyager.storage.secret-key", () -> Rustfs.SECRET_KEY);
    for (var service : new String[] {"user-service", "community-service", "recommend-service"}) {
      registry.add(
          "spring.cloud.discovery.client.simple.instances." + service + "[0].uri", USERS::url);
    }
  }

  @Autowired StringRedisTemplate redis;
  @Autowired RabbitTemplate rabbit;

  @BeforeEach
  void indexTheTestDatabase() {
    USERS.indexed = collection("messages");
  }

  @AfterEach
  void restore() {
    USERS.recover();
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

  record Chat(Member a, Member b, String id) {}

  Chat chat() {
    var pair = friends();
    return new Chat(
        pair.a(), pair.b(), body(open(pair.a(), pair.b().id())).path("id").asString());
  }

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

  static String messageableKey(Member one, Member other) {
    String x = one.id().toString();
    String y = other.id().toString();
    return "messaging:messageable:" + (x.compareTo(y) < 0 ? x + ":" + y : y + ":" + x);
  }
}
