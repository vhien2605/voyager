package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** TC-008: khoá, mở khoá báo cho service khác bằng {@code user.lock.changed}, chỉ có mã. */
@TestPropertySource(properties = "voyager.outbox.poll-interval=5s")
class AccountLockEventIntegrationTest extends SocialTestSupport {
  private static final String QUEUE = "test.lock.q";

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static final FakeKeycloak KEYCLOAK =
      new FakeKeycloak(
          exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/token")) {
              FakeKeycloak.reply(exchange, 200, FakeKeycloak.token("admin-token", 60));
            } else if (path.endsWith("/role-mappings/realm/composite")) {
              FakeKeycloak.reply(exchange, 200, "[{\"id\":\"id-USER\",\"name\":\"USER\"}]");
            } else if (exchange.getRequestMethod().equals("GET")) {
              FakeKeycloak.reply(exchange, 200, "{\"enabled\":true}");
            } else {
              FakeKeycloak.reply(exchange, 204, "");
            }
          });

  static {
    RABBIT.start();
  }

  @DynamicPropertySource
  static void keycloakProperties(DynamicPropertyRegistry registry) {
    registry.add("voyager.keycloak.base-url", KEYCLOAK::url);
    registry.add("voyager.keycloak.client-secret", () -> "test-secret");
    registry.add("voyager.keycloak.poll-interval", () -> "1h");
  }

  @AfterAll
  static void stop() {
    KEYCLOAK.stop();
  }

  @Autowired AmqpAdmin broker;
  @Autowired RabbitTemplate rabbit;

  private final String admin = token(UUID.randomUUID(), KEY, List.of("USER", "ADMIN"), 300);
  private Member target;

  @BeforeEach
  void account() {
    broker.declareQueue(new Queue(QUEUE));
    broker.declareBinding(
        new Binding(
            QUEUE, Binding.DestinationType.QUEUE, "voyager.user", "user.lock.changed", null));
    target = member();
    jdbc.update("delete from outbox_events");
    broker.purgeQueue(QUEUE);
  }

  @Test
  void eachChangeSendsOneEventWithOnlyTheId() {
    for (boolean locked : List.of(true, false)) {
      lock(target.id(), locked, 200);

      // Vòng quét dự phòng là 5 giây, nên tới trong 2 giây là do phát ngay sau commit.
      var message = rabbit.receive(QUEUE, 2_000);
      assertThat(message).isNotNull();
      var envelope = json.readTree(message.getBody());
      assertThat(envelope.get("type").asString()).isEqualTo("user.lock.changed");
      assertThat(envelope.get("payload").toString())
          .isEqualTo("{\"userId\":\"" + target.id() + "\"}");
      assertThat(rabbit.receive(QUEUE, 200)).as("không phát lặp").isNull();
      assertThat(count("user.lock.changed")).isEqualTo(locked ? 1 : 2);
    }
  }

  @Test
  void aRequestThatChangesNothingSendsNoLockEvent() {
    lock(target.id(), false, 200);
    assertThat(count("user.lock.changed")).isZero();

    lock(target.id(), true, 200);
    lock(target.id(), true, 200);

    assertThat(count("user.lock.changed")).isEqualTo(1);
    assertThat(count("user.search.changed")).as("chỉ mục tìm người như cũ").isEqualTo(3);
  }

  @Test
  void anAccountOutsideTheDirectorySendsNothing() {
    lock(UUID.randomUUID(), true, 200);

    assertThat(count("user.lock.changed")).isZero();
  }

  @Test
  void requestsAtTheSameTimeChangeOnceAndSendOnce() throws Exception {
    for (int round = 0; round < 5; round++) {
      var other = member();
      jdbc.update("delete from outbox_events");
      var requests =
          java.util.stream.IntStream.range(0, 6)
              .mapToObj(i -> task(() -> status(other.id(), true)))
              .toList();

      assertThat(together(requests)).allMatch(response -> response.statusCode() == 200);
      assertThat(count("user.lock.changed")).isEqualTo(1);
    }
  }

  /** Cùng giao dịch: không ghi được event thì tài khoản không đổi trạng thái. */
  @Test
  void aChangeWithoutItsEventIsNotKept() {
    jdbc.execute(
        "create function refuse_lock_changed() returns trigger language plpgsql as"
            + " $$ begin raise exception 'no'; end $$");
    jdbc.execute(
        "create trigger refuse before insert on outbox_events for each row"
            + " when (new.type = 'user.lock.changed') execute function refuse_lock_changed()");
    try {
      lock(target.id(), true, 503);
    } finally {
      jdbc.execute("drop trigger refuse on outbox_events");
      jdbc.execute("drop function refuse_lock_changed");
    }

    assertThat(locked()).isFalse();
    assertThat(count("user.search.changed")).isZero();
  }

  @Test
  void aFailedWriteSendsNoEvent() {
    jdbc.execute(
        "create function fail_lock_write() returns trigger language plpgsql as"
            + " $$ begin raise exception 'no'; end $$");
    jdbc.execute(
        "create trigger fail_lock_write before update on users"
            + " for each row execute function fail_lock_write()");
    try {
      lock(target.id(), true, 503);
    } finally {
      jdbc.execute("drop trigger fail_lock_write on users");
      jdbc.execute("drop function fail_lock_write");
    }

    assertThat(count("user.lock.changed")).isZero();
  }

  @Test
  void aLockMadeWhileTheBrokerIsDownArrivesAfterItReturns() throws Exception {
    RABBIT.execInContainer("rabbitmqctl", "stop_app");
    try {
      lock(target.id(), true, 200);
    } finally {
      RABBIT.execInContainer("rabbitmqctl", "start_app");
      RABBIT.execInContainer("rabbitmqctl", "await_startup");
    }
    // Hàng đợi bền nên còn lại sau khi broker chạy lại; vòng quét phát bù.
    var message = rabbit.receive(QUEUE, 30_000);

    assertThat(message).isNotNull();
    assertThat(new String(message.getBody())).contains(target.id().toString());
  }

  private java.net.http.HttpResponse<String> status(UUID user, boolean locked) {
    return send(
        "PUT", "/api/admin/users/" + user + "/status", admin, "{\"locked\":" + locked + "}");
  }

  private void lock(UUID user, boolean locked, int expected) {
    var response = status(user, locked);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(expected);
  }

  private boolean locked() {
    return jdbc.queryForObject(
        "select locked from users where user_id = ?", Boolean.class, target.id());
  }

  private int count(String type) {
    return jdbc.queryForObject(
        "select count(*) from outbox_events where type = ?", Integer.class, type);
  }
}
