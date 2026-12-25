package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** PostgreSQL hoặc Redis ngừng rồi chạy lại. Container riêng để không đụng các test khác. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      "voyager.media-link.secret=" + HttpTestSupport.LINK_SECRET,
      "voyager.keycloak.client-secret=test-secret",
      "voyager.social-events.retry.delay=500ms"
    })
@Import(HttpTestSupport.TestKeys.class)
@ExtendWith(OutputCaptureExtension.class)
@DirtiesContext
class OutageIntegrationTest extends HttpTestSupport {
  private static final int POSTGRES_PORT = freePort();
  private static final int REDIS_PORT = freePort();

  @ServiceConnection
  static final PostgreSQLContainer DATABASE =
      fixed(new PostgreSQLContainer("postgres:16-alpine"), POSTGRES_PORT, 5432);

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> CACHE =
      fixed(
          new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379), REDIS_PORT, 6379);

  @ServiceConnection
  static final RabbitMQContainer BROKER = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static final FakeUserService USERS = new FakeUserService();

  static {
    // Khởi động lần lượt trên luồng này: chạy song song thì lambda đổi cổng đợi class khởi tạo xong.
    DATABASE.start();
    CACHE.start();
    BROKER.start();
  }

  @DynamicPropertySource
  static void userService(DynamicPropertyRegistry registry) {
    registry.add("voyager.keycloak.base-url", USERS::url);
    registry.add("spring.cloud.discovery.client.simple.instances.user-service[0].uri", USERS::url);
  }

  @Autowired StringRedisTemplate redis;
  @Autowired RabbitTemplate rabbit;

  /** Cổng cố định để container chạy lại vẫn ở chỗ cũ. */
  private static <T extends GenericContainer<?>> T fixed(T container, int host, int inside) {
    container.withCreateContainerCmdModifier(
        command ->
            command
                .getHostConfig()
                .withPortBindings(
                    new PortBinding(Ports.Binding.bindPort(host), new ExposedPort(inside))));
    return container;
  }

  private static int freePort() {
    try (var socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void stop(GenericContainer<?> container) {
    container.getDockerClient().stopContainerCmd(container.getContainerId()).exec();
  }

  private static void start(GenericContainer<?> container) {
    container.getDockerClient().startContainerCmd(container.getContainerId()).exec();
  }

  private String chat(Member a, Member b) {
    USERS.befriend(a.id(), b.id());
    return body(open(a, b.id())).path("id").asString();
  }

  @Test
  void postgresDownGives503InAboutThreeSecondsAndComesBack(CapturedOutput output) {
    var a = member();
    var b = member();
    var id = chat(a, b);
    post(a, id, "trước");
    var other = member();
    USERS.befriend(a.id(), other.id());
    List<Supplier<HttpResponse<String>>> calls =
        List.of(
            () -> open(a, b.id()),
            () -> open(a, other.id()),
            () -> view(a, id),
            () -> read(a, id, ""),
            () -> call("GET", BASE + "/" + id + "/messages/1", a.token()),
            () -> post(a, id, "trong lúc ngừng"));

    stop(DATABASE);
    try {
      for (var it : calls) {
        long started = System.nanoTime();
        var response = it.get();
        var waited = since(started);
        System.out.println("PostgreSQL ngừng: " + response.statusCode() + " sau " + waited);
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(code(response)).isEqualTo("DEPENDENCY_UNAVAILABLE");
        assertThat(waited).isLessThan(Duration.ofSeconds(4));
      }
    } finally {
      start(DATABASE);
    }

    await(Duration.ofSeconds(30), () -> view(a, id).statusCode() == 200);
    assertThat(post(a, id, "sau").statusCode()).isEqualTo(201);
    // Mỗi request hỏng đúng một dòng cảnh báo, không có ERROR. (HikariCP tự ghi trace một lần cho
    // mỗi kết nối bị PostgreSQL cắt, không theo request.)
    assertThat(output.getOut().split("Database chưa trả lời", -1).length - 1)
        .isGreaterThanOrEqualTo(calls.size());
    assertThat(output.getOut()).doesNotContain(" ERROR ");
  }

  @Test
  void redisDownStillAnswersPostsFromUserService() {
    var a = member();
    var b = member();
    USERS.befriend(a.id(), b.id());
    USERS.name(a.id(), "An");
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into posts (id, author_id, client_post_id, body, visibility, created_at)"
            + " values (?, ?, gen_random_uuid(), 'bài', 'FRIENDS', now())",
        id,
        a.id());

    stop(CACHE);
    try {
      var response = call("GET", "/api/posts/" + id, b.token());
      assertThat(response.statusCode()).isEqualTo(200);
      USERS.unfriend(a.id(), b.id());
      assertThat(call("GET", "/api/posts/" + id, b.token()).statusCode()).isEqualTo(404);
    } finally {
      start(CACHE);
    }
    await(Duration.ofSeconds(30), this::reachable);
  }

  @Test
  void redisDownLetsAReactionThroughWithAWarning(CapturedOutput output) {
    var a = member();
    var b = member();
    USERS.name(a.id(), "An");
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into posts (id, author_id, client_post_id, body, visibility, created_at)"
            + " values (?, ?, gen_random_uuid(), 'bài', 'PUBLIC', now())",
        id,
        a.id());

    stop(CACHE);
    try {
      var response =
          send("PUT", "/api/posts/" + id + "/reaction", b.token(), "{\"kind\":\"LIKE\"}");
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(output.getOut()).contains("bỏ giới hạn 60 cảm xúc");
    } finally {
      start(CACHE);
    }
    await(Duration.ofSeconds(45), this::reachable);
  }

  @Test
  void redisDownClosesModerationButKeepsEveryOtherPathOpen() {
    var id = UUID.randomUUID();
    var moderator = new Member(id, token(id, KEY, List.of("USER", "MODERATOR"), 3600));
    var path = "/api/moderation/posts/" + UUID.randomUUID();
    assertThat(call("DELETE", path, moderator.token()).statusCode()).isNotIn(401, 403, 503);

    stop(CACHE);
    try {
      var response = call("DELETE", path, moderator.token());
      assertThat(response.statusCode()).isEqualTo(503);
      assertThat(code(response)).isEqualTo("DEPENDENCY_UNAVAILABLE");
      assertThat(call("GET", BASE, moderator.token()).statusCode()).isEqualTo(200);
    } finally {
      start(CACHE);
    }
    await(Duration.ofSeconds(30), this::reachable);
  }

  @Test
  void rabbitDownDoesNotSlowSendingAndTheEventLeavesOnceWhenItIsBack(CapturedOutput output)
      throws Exception {
    var members = IntStream.range(0, 50).mapToObj(i -> member()).toList();
    var id = group(members);
    var sender = members.getFirst();
    try (var events = new ChatEvents(rabbit)) {
      broker("stop_app");
      try {
        long started = System.nanoTime();
        var sent = post(sender, id, "khi RabbitMQ ngừng");
        var waited = since(started);
        System.out.println("ĐO RabbitMQ ngừng, gửi một tin mất " + waited);
        assertThat(sent.statusCode()).isEqualTo(201);
        assertThat(waited).isLessThan(Duration.ofSeconds(1));
        for (var reader : members.subList(1, 50)) {
          assertThat(markRead(reader, id, 1).statusCode()).isEqualTo(204);
        }
        // Đủ lâu cho vòng gửi Receipt chạy và hỏng.
        pause(2500);
        assertThat(
                jdbc.queryForList(
                    "select type from outbox_events where payload like ?",
                    String.class,
                    "%" + id + "%"))
            .containsExactly("chat.message.created");
      } finally {
        broker("start_app");
      }

      await(
          Duration.ofSeconds(60),
          () -> {
            try {
              return !events.of(id).isEmpty();
            } catch (AmqpException e) {
              return false;
            }
          });
      await(
          () ->
              jdbc.queryForObject("select count(*) from outbox_events", Integer.class) == 0);
      pause(2000);
      assertThat(events.of(id, "chat.message.created")).hasSize(1);
      // Tín hiệu của vòng hỏng bị bỏ, nhưng con trỏ vẫn đúng.
      assertThat(events.of(id, "chat.receipts.changed")).isEmpty();
      var view = body(view(sender, id));
      var reads = new ArrayList<Long>();
      view.path("members").forEach(it -> reads.add(it.path("readSeq").asLong()));
      assertThat(reads).hasSize(50).containsOnly(1L);
      assertThat(output.getOut()).contains("Bỏ một vòng tín hiệu Receipt");
    }
    await(Duration.ofSeconds(60), () -> consumers("community.social.q") > 0);
  }

  private void broker(String command) throws Exception {
    assertThat(BROKER.execInContainer("rabbitmqctl", command).getExitCode()).isZero();
  }

  private long consumers(String queue) {
    return rabbit.execute(channel -> channel.queueDeclarePassive(queue)).getConsumerCount();
  }

  @Test
  void redisDownStillSendsAndEventsWaitInTheRetryQueue(CapturedOutput output) {
    var a = member();
    var b = member();
    var id = chat(a, b);
    post(a, id, "trước");
    String key =
        "community:messageable:"
            + (a.id().toString().compareTo(b.id().toString()) < 0
                ? a.id() + ":" + b.id()
                : b.id() + ":" + a.id());
    assertThat(redis.hasKey(key)).isTrue();

    stop(CACHE);
    try {
      pause(500);
      int asked = USERS.messageableCalls.get();
      long started = System.nanoTime();
      var sent = post(a, id, "Redis ngừng");
      var waited = since(started);
      System.out.println("Redis ngừng, gửi một tin mất " + waited);
      assertThat(sent.statusCode()).isEqualTo(201);
      assertThat(waited).isLessThan(Duration.ofMillis(900));
      assertThat(USERS.messageableCalls.get()).isEqualTo(asked + 1);
      assertThat(output.getOut()).contains("bỏ giới hạn 60 tin");
      assertThat(view(a, id).statusCode()).isEqualTo(200);

      publishRemoved(a, b, null);
      await(() -> ready("community.social.q.retry") + ready("community.social.q") >= 1);
      publishRemoved(a, b, CLOCK.millis() - Duration.ofHours(25).toMillis());
      await(() -> ready("community.social.q.dlq") == 1);
    } finally {
      start(CACHE);
    }

    // Lettuce nối lại theo nhịp tăng dần (tối đa 30 giây).
    long restarted = System.nanoTime();
    await(Duration.ofSeconds(45), this::reachable);
    System.out.println("Redis chạy lại, nối lại sau " + since(restarted));
    await(
        Duration.ofSeconds(45),
        () ->
            ready("community.social.q.retry") == 0
                && ready("community.social.q") == 0
                && reachable());
    assertThat(ready("community.social.q.dlq")).isEqualTo(1);
  }

  private boolean reachable() {
    try {
      redis.hasKey("x");
      return true;
    } catch (RuntimeException e) {
      return false;
    }
  }

  private void publishRemoved(Member a, Member b, Long firstFailure) {
    String envelope =
        ("{\"eventId\":\"%s\",\"type\":\"social.friend.removed\",\"version\":1,"
                + "\"occurredAt\":\"2026-12-24T00:00:00Z\","
                + "\"payload\":{\"userA\":\"%s\",\"userB\":\"%s\"}}")
            .formatted(UUID.randomUUID(), a.id(), b.id());
    var message = MessageBuilder.withBody(envelope.getBytes());
    if (firstFailure != null) {
      message.setHeader("x-first-failure", firstFailure);
    }
    rabbit.send("voyager.user", "social.friend.removed", message.build());
  }

  private long ready(String queue) {
    return rabbit.execute(channel -> channel.queueDeclarePassive(queue)).getMessageCount();
  }
}
