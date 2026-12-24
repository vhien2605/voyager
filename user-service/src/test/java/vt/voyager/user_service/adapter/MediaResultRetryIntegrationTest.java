package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** Database lỗi lâu thì kết quả ảnh chờ ở hàng thử lại, không mất và không chặn người khác. */
@DirtiesContext
@TestPropertySource(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=true",
      "voyager.media-result.retry.delay=500ms"
    })
class MediaResultRetryIntegrationTest extends ApiTestSupport {

  private static final String QUEUE = "user.media-result.q";
  private static final String DEAD = QUEUE + ".dlq";

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static {
    REDIS.start();
    RABBIT.start();
  }

  @Autowired RabbitTemplate rabbit;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void drain() throws InterruptedException {
    // Chờ message của ca trước xử lý xong rồi mới dọn.
    Thread.sleep(4_000);
    while (rabbit.receive(DEAD) != null) {}
  }

  @AfterEach
  void databaseWorksAgain() {
    jdbc.execute("drop trigger if exists fail_avatar on user_avatars");
    jdbc.execute("drop function if exists fail_avatar()");
  }

  @Test
  void aResultSurvivesAnOutageAndIsAppliedOnce() throws Exception {
    UUID waiting = processing();
    failWritesOf(waiting);
    UUID event = UUID.randomUUID();

    deliver(event, waiting);
    // Lâu hơn khoảng 3 giây của cách thử cũ.
    Thread.sleep(5_000);
    assertThat(status(waiting)).isEqualTo("PROCESSING");
    databaseWorksAgain();
    await(() -> status(waiting).equals("READY"), Duration.ofSeconds(10));
    deliver(event, waiting);
    Thread.sleep(1_000);

    assertThat(
            jdbc.queryForList(
                "select type from activity_entries where user_id = ? and type = 'AVATAR_CHANGED'",
                String.class,
                waiting))
        .hasSize(1);
    assertThat(rabbit.receive(DEAD)).isNull();
  }

  @Test
  void anotherUsersResultIsProcessedWhileOneWaits() throws Exception {
    UUID waiting = processing();
    UUID other = processing();
    failWritesOf(waiting);

    deliver(UUID.randomUUID(), waiting);
    deliver(UUID.randomUUID(), other);

    await(() -> status(other).equals("READY"), Duration.ofSeconds(2));
    databaseWorksAgain();
    await(() -> status(waiting).equals("READY"), Duration.ofSeconds(10));
  }

  @Test
  void aMalformedResultGoesToTheDeadLetterQueueAtOnce() {
    rabbit.send("voyager.media", "media.ready", new Message("khong phai json".getBytes()));

    Message dead = rabbit.receive(DEAD, 2_000);
    assertThat(dead).isNotNull();
    assertThat(new String(dead.getBody())).isEqualTo("khong phai json");
  }

  @Test
  void aResultStillFailingAfterADayGoesToTheDeadLetterQueue() {
    UUID user = processing();
    failWritesOf(user);
    UUID event = UUID.randomUUID();
    var message = result(event, user);
    message
        .getMessageProperties()
        .setHeader(
            "x-first-failure", System.currentTimeMillis() - Duration.ofHours(25).toMillis());

    rabbit.send("voyager.media", "media.ready", message);

    Message dead = rabbit.receive(DEAD, 2_000);
    assertThat(dead).isNotNull();
    assertThat(new String(dead.getBody(), StandardCharsets.UTF_8)).contains(event.toString());
  }

  /** Người đang chờ ảnh đầu tiên. */
  private UUID processing() {
    UUID user = UUID.randomUUID();
    call("GET", "/api/users/me", token(user, KEY, List.of("USER"), 300));
    jdbc.update(
        "insert into user_avatars (user_id, request_seq, status) values (?, 1, 'PROCESSING')", user);
    return user;
  }

  private void failWritesOf(UUID user) {
    jdbc.execute(
        "create function fail_avatar() returns trigger language plpgsql as "
            + "$$ begin raise exception 'test'; end $$");
    jdbc.execute(
        "create trigger fail_avatar before update on user_avatars for each row when (old.user_id = '"
            + user
            + "') execute function fail_avatar()");
  }

  private String status(UUID user) {
    return jdbc.queryForObject(
        "select status from user_avatars where user_id = ?", String.class, user);
  }

  private void deliver(UUID event, UUID user) {
    rabbit.send("voyager.media", "media.ready", result(event, user));
  }

  private static Message result(UUID event, UUID user) {
    String body =
        """
        {"eventId":"%s","type":"media.ready","version":1,"occurredAt":"2026-12-23T00:00:00Z",
         "payload":{"userId":"%s","requestSeq":1,"assetId":"%s",
                    "url512":"http://cdn/512","url128":"http://cdn/128"}}"""
            .formatted(event, user, UUID.randomUUID());
    return new Message(body.getBytes(StandardCharsets.UTF_8));
  }

  private static void await(java.util.function.BooleanSupplier condition, Duration limit)
      throws InterruptedException {
    long deadline = System.nanoTime() + limit.toNanos();
    while (!condition.getAsBoolean()) {
      assertThat(System.nanoTime()).as("hết thời gian chờ").isLessThan(deadline);
      Thread.sleep(100);
    }
  }
}
