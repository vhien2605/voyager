package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import vt.voyager.user_service.domain.event.UserFollowed;
import vt.voyager.user_service.domain.port.EventPublisherPort;

/** TC-016 của M16: phát ngay sau commit, không mất event khi RabbitMQ ngừng. */
@TestPropertySource(properties = "voyager.outbox.poll-interval=10s")
class OutboxRelayIntegrationTest extends SocialTestSupport {
  private static final String QUEUE = "notification.q";

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static {
    RABBIT.start();
  }

  @Autowired RabbitTemplate rabbit;
  @Autowired EventPublisherPort events;
  @Autowired TransactionTemplate transaction;

  @BeforeEach
  void drain() {
    jdbc.update("delete from outbox_events");
    jdbc.update("delete from friend_request_log");
    while (rabbit.receive(QUEUE) != null) {}
  }

  @Test
  void anInvitationReachesTheQueueRightAfterTheAnswer() {
    var an = member();
    var binh = member();

    invite(an, binh);

    // Vòng quét dự phòng là 10 giây, nên tới trong 1 giây chỉ có thể do phát ngay.
    var message = rabbit.receive(QUEUE, 1_000);
    assertThat(message).isNotNull();
    assertThat(new String(message.getBody())).contains(an.id().toString(), "social.friend.requested");
    assertThat(rabbit.receive(QUEUE, 200)).as("không phát lặp").isNull();
  }

  @Test
  void aBacklogLargerThanOneBatchIsSentInOneGo() {
    transaction.executeWithoutResult(
        status -> IntStream.range(0, 230).forEach(i -> events.publish(anyEvent())));

    assertThat(receive(230, Duration.ofSeconds(4))).hasSize(230).doesNotHaveDuplicates();
  }

  @Test
  void aRolledBackChangeIsNeverSent() {
    transaction.executeWithoutResult(
        status -> {
          events.publish(anyEvent());
          status.setRollbackOnly();
        });

    assertThat(rabbit.receive(QUEUE, 500)).isNull();
  }

  @Test
  void invitationsMadeWhileTheBrokerIsDownArriveAfterItReturns() throws Exception {
    var sender = member();
    var others = IntStream.range(0, 5).mapToObj(i -> member()).toList();
    RABBIT.execInContainer("rabbitmqctl", "stop_app");
    try {
      for (var other : others) {
        long start = System.nanoTime();
        assertThat(invite(sender, other).statusCode()).isEqualTo(200);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(1));
      }
    } finally {
      RABBIT.execInContainer("rabbitmqctl", "start_app");
      RABBIT.execInContainer("rabbitmqctl", "await_startup");
    }

    var bodies = receive(5, Duration.ofSeconds(30));

    for (var other : others) {
      assertThat(bodies).anyMatch(body -> body.contains(other.id().toString()));
    }
  }

  private static UserFollowed anyEvent() {
    return new UserFollowed(UUID.randomUUID(), UUID.randomUUID());
  }

  private List<String> receive(int count, Duration within) {
    var limit = Instant.now().plus(within);
    var bodies = new ArrayList<String>();
    while (bodies.size() < count && Instant.now().isBefore(limit)) {
      try {
        var message = rabbit.receive(QUEUE, 200);
        if (message != null) {
          bodies.add(new String(message.getBody()));
        }
      } catch (org.springframework.amqp.AmqpException e) {
        // Broker đang khởi động lại, thử tiếp tới hết hạn.
      }
    }
    return bodies;
  }
}
