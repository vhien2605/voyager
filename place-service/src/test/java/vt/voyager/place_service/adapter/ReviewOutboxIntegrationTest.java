package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import vt.voyager.place_service.domain.event.DomainEvent;
import vt.voyager.place_service.domain.port.EventPublisherPort;

/** Outbox phát ra {@code voyager.place} sau commit, vòng quét phát bù. */
@TestPropertySource(properties = "voyager.outbox.poll-interval=300ms")
class ReviewOutboxIntegrationTest extends ReviewTestSupport {

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static {
    RABBIT.start();
  }

  record Probe(UUID id) implements DomainEvent {
    @Override
    public String type() {
      return "test.probe";
    }
  }

  @Autowired EventPublisherPort events;
  @Autowired TransactionTemplate tx;
  @Autowired RabbitTemplate rabbit;
  @Autowired TopicExchange placeExchange;

  @Test
  void chiPhatKhiCommitVaVongQuetVotDongConSot() {
    var admin = new RabbitAdmin(rabbit);
    var queue = new Queue("test.place.q", false);
    admin.declareExchange(placeExchange);
    admin.declareQueue(queue);
    admin.declareBinding(
        new Binding(queue.getName(), Binding.DestinationType.QUEUE, "voyager.place", "test.#", null));
    var rolledBack = UUID.randomUUID();
    var sent = UUID.randomUUID();

    tx.executeWithoutResult(
        status -> {
          events.publish(new Probe(rolledBack));
          status.setRollbackOnly();
        });
    tx.executeWithoutResult(status -> events.publish(new Probe(sent)));

    var envelope = json.readTree(receive(queue).getBody());
    assertThat(envelope.path("type").asString()).isEqualTo("test.probe");
    assertThat(envelope.path("source").asString()).isEqualTo("place-service");
    assertThat(envelope.path("version").asInt()).isEqualTo(1);
    assertThat(envelope.path("eventId").asString()).isNotBlank();
    assertThat(envelope.path("occurredAt").asString()).isNotBlank();
    assertThat(envelope.path("payload").path("id").asString()).isEqualTo(sent.toString());

    // Dòng ghi thẳng, không ai đánh thức relay: vòng quét phải vớt.
    jdbc.update(
        "insert into outbox_events (event_id, type, payload, created_at)"
            + " values (?, 'test.left', '{}', now())",
        UUID.randomUUID());
    assertThat(json.readTree(receive(queue).getBody()).path("type").asString())
        .isEqualTo("test.left");
    assertThat(rabbit.receive(queue.getName(), 500)).isNull();
    assertThat(count("select count(*) from outbox_events")).isZero();
  }

  private Message receive(Queue queue) {
    var message = rabbit.receive(queue.getName(), 10_000);
    assertThat(message).isNotNull();
    return message;
  }
}
