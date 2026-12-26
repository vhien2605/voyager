package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import software.amazon.awssdk.services.s3.S3Client;
import vt.voyager.user_service.adapter.outbound.messaging.RabbitOutboxRelay;

/** TC-012, TC-015, TC-016 phía user-service; RustFS và RabbitMQ thật, media-worker giả lập. */
class AvatarIntegrationTest extends ApiTestSupport {

  private static final String TICKETS = "/api/users/me/avatar/tickets";

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static final GenericContainer<?> STORAGE =
      new GenericContainer<>("rustfs/rustfs:1.0.1")
          .withEnv("RUSTFS_ACCESS_KEY", "testaccess")
          .withEnv("RUSTFS_SECRET_KEY", "testsecret123")
          .withExposedPorts(9000)
          .waitingFor(Wait.forHttp("/health").forPort(9000));

  static {
    REDIS.start();
    RABBIT.start();
    STORAGE.start();
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add(
        "voyager.storage.endpoint",
        () -> "http://localhost:" + STORAGE.getMappedPort(9000));
    registry.add("voyager.storage.access-key", () -> "testaccess");
    registry.add("voyager.storage.secret-key", () -> "testsecret123");
    registry.add("spring.rabbitmq.listener.simple.auto-startup", () -> "true");
  }

  @TestConfiguration
  static class FakeWorker {
    @Bean
    Declarables observedRequests() {
      var exchange = new TopicExchange("voyager.user");
      var queue = new Queue("test.media");
      // Chỉ yêu cầu xử lý ảnh: exchange này còn mang event khác, như đổi thông tin tìm người.
      return new Declarables(
          exchange, queue, BindingBuilder.bind(queue).to(exchange).with("media.#"));
    }
  }

  @Autowired S3Client storage;
  @Autowired RabbitTemplate rabbit;
  @Autowired JdbcTemplate jdbc;
  @Autowired RabbitOutboxRelay relay;

  private UUID user;
  private String token;

  @BeforeEach
  void prepare() {
    try {
      storage.createBucket(b -> b.bucket("voyager-uploads"));
    } catch (software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException
        | software.amazon.awssdk.services.s3.model.BucketAlreadyExistsException ignored) {
      // đã tạo ở test trước
    }
    jdbc.update("delete from outbox_events");
    while (rabbit.receive("test.media") != null) {
      rabbit.receive("test.media");
    }
    user = UUID.randomUUID();
    token = token(user, KEY, List.of("USER"), 300);
    call("GET", "/api/users/me", token);
  }

  @ParameterizedTest
  @CsvSource({
    "image/jpeg, 5242880, 201",
    "image/webp, 1, 201",
    "image/png, 5242881, 400",
    "image/gif, 10, 400",
    "image/jpeg, 0, 400"
  })
  void issuesATicketOnlyForAnAllowedTypeAndSize(String type, long length, int status) {
    var response = ticket(type, length);

    assertThat(response.statusCode()).isEqualTo(status);
    if (status == 201) {
      assertThat(response.body()).contains("ticketId", "uploadUrl", "expiresAt", "X-Amz-Signature");
    }
  }

  @Test
  void theStorageRejectsAnUploadThatDoesNotMatchTheTicket() {
    String url = field(ticket("image/jpeg", 5).body(), "uploadUrl");

    assertThat(upload(url, "image/jpeg", "1234567")).isEqualTo(403);
    assertThat(upload(url, "image/png", "12345")).isEqualTo(403);
    assertThat(upload(url, "image/jpeg", "12345")).isEqualTo(200);
  }

  @Test
  void confirmingPublishesOneRequestAndCanBeRepeated() {
    String ticket = uploadedTicket();

    var first = confirm(ticket, token);
    var second = confirm(ticket, token);
    relay.relay();

    assertThat(first.statusCode()).isEqualTo(202);
    assertThat(second.body()).isEqualTo(first.body()).contains("\"status\":\"PROCESSING\"");
    Message request = rabbit.receive("test.media", 5000);
    assertThat(body(request))
        .contains("\"type\":\"media.upload.requested\"", "\"userId\":\"" + user + "\"")
        .contains("\"requestSeq\":1", "\"contentType\":\"image/jpeg\"", "\"objectKey\":\"");
    assertThat(rabbit.receive("test.media", 500)).isNull();
  }

  @Test
  void refusesToConfirmAnotherUsersTicketOrAMissingFile() {
    String ticket = field(ticket("image/jpeg", 5).body(), "ticketId");
    var stranger = token(UUID.randomUUID(), KEY, List.of("USER"), 300);
    call("GET", "/api/users/me", stranger);

    assertThat(confirm(ticket, stranger).statusCode()).isEqualTo(404);
    var missing = confirm(ticket, token);
    assertThat(missing.statusCode()).isEqualTo(409);
    assertThat(missing.body()).contains("UPLOAD_MISSING");
  }

  @Test
  void appliesOnlyTheLatestResultAndDeletesWhatItReplaces() {
    confirm(uploadedTicket(), token);
    confirm(uploadedTicket(), token);
    UUID old = UUID.randomUUID();
    UUID latest = UUID.randomUUID();

    deliver("media.ready", UUID.randomUUID(), ready(2, latest));
    awaitProfile("\"status\":\"READY\"");
    deliver("media.ready", UUID.randomUUID(), ready(1, old));
    awaitDeletion(old);

    assertThat(me()).contains("\"url512\":\"http://cdn/" + latest + "/512\"");
    UUID next = UUID.randomUUID();
    confirm(uploadedTicket(), token);
    UUID event = UUID.randomUUID();
    deliver("media.ready", event, ready(3, next));
    deliver("media.ready", event, ready(3, next));
    awaitDeletion(latest);

    assertThat(me()).contains("http://cdn/" + next + "/512");
    assertThat(
            jdbc.queryForList(
                "select type from activity_entries where user_id = ? and type = 'AVATAR_CHANGED'",
                String.class,
                user))
        .hasSize(2);
  }

  @Test
  void keepsTheOldPictureWhenProcessingFails() {
    confirm(uploadedTicket(), token);
    UUID first = UUID.randomUUID();
    deliver("media.ready", UUID.randomUUID(), ready(1, first));
    awaitProfile("\"status\":\"READY\"");
    confirm(uploadedTicket(), token);

    deliver(
        "media.failed",
        UUID.randomUUID(),
        "{\"userId\":\"" + user + "\",\"requestSeq\":2,\"reason\":\"NOT_AN_IMAGE\"}");

    awaitProfile("\"status\":\"FAILED\"");
    assertThat(me()).contains("\"error\":\"NOT_AN_IMAGE\"", "http://cdn/" + first + "/512");
  }

  @Test
  void sendsAResultThatKeepsFailingToTheDeadLetterQueue() {
    deliver("media.ready", UUID.randomUUID(), "{\"userId\":\"khong-phai-uuid\"}");

    Message dead = rabbit.receive("user.media-result.q.dlq", 30_000);
    assertThat(dead).isNotNull();
  }

  private HttpResponse<String> ticket(String type, long length) {
    return send(
        "POST",
        TICKETS,
        token,
        "{\"contentType\":\"" + type + "\",\"contentLength\":" + length + "}");
  }

  private String uploadedTicket() {
    String body = ticket("image/jpeg", 5).body();
    assertThat(upload(field(body, "uploadUrl"), "image/jpeg", "12345")).isEqualTo(200);
    return field(body, "ticketId");
  }

  private HttpResponse<String> confirm(String ticket, String as) {
    return call("POST", TICKETS + "/" + ticket + "/confirm", as);
  }

  private int upload(String url, String type, String content) {
    var request =
        HttpRequest.newBuilder(URI.create(url))
            .header("Content-Type", type)
            .PUT(HttpRequest.BodyPublishers.ofString(content))
            .build();
    try {
      return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private String ready(long seq, UUID asset) {
    return """
        {"userId":"%s","requestSeq":%d,"assetId":"%s",
         "url512":"http://cdn/%s/512","url128":"http://cdn/%s/128"}"""
        .formatted(user, seq, asset, asset, asset);
  }

  private void deliver(String type, UUID eventId, String payload) {
    String envelope =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,"
            .formatted(eventId, type)
            + "\"occurredAt\":\"2026-12-23T00:00:00Z\",\"payload\":"
            + payload
            + "}";
    rabbit.send(
        "voyager.media",
        type,
        new Message(envelope.getBytes(StandardCharsets.UTF_8)));
  }

  private String me() {
    return call("GET", "/api/users/me", token).body();
  }

  private void awaitProfile(String expected) {
    await(() -> me().contains(expected));
  }

  private void awaitDeletion(UUID asset) {
    await(
        () -> {
          relay.relay();
          Message message = rabbit.receive("test.media", 200);
          return message != null
              && body(message).contains("media.delete.requested")
              && body(message).contains(asset.toString());
        });
  }

  private static void await(java.util.function.BooleanSupplier condition) {
    long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
    while (!condition.getAsBoolean()) {
      assertThat(System.nanoTime()).as("hết thời gian chờ").isLessThan(deadline);
      try {
        Thread.sleep(100);
      } catch (InterruptedException e) {
        throw new IllegalStateException(e);
      }
    }
  }

  private static String body(Message message) {
    assertThat(message).isNotNull();
    return new String(message.getBody(), StandardCharsets.UTF_8);
  }

  private static String field(String json, String name) {
    var matcher = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(json);
    assertThat(matcher.find()).as("%s trong %s", name, json).isTrue();
    return matcher.group(1);
  }
}
