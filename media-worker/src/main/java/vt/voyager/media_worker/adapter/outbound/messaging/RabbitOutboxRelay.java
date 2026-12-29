package vt.voyager.media_worker.adapter.outbound.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.entity.JpaOutboxEvent;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.repository.SpringDataOutboxRepository;

/** Phát outbox lên RabbitMQ; chỉ đánh dấu đã phát khi broker xác nhận. */
@Component
@RequiredArgsConstructor
public class RabbitOutboxRelay {
  public static final String EXCHANGE = "voyager.media";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final SpringDataOutboxRepository outbox;
  private final RabbitTemplate rabbit;
  private final JsonMapper json;
  private final Clock clock;

  @Scheduled(
      initialDelayString = "${voyager.outbox.poll-interval}",
      fixedDelayString = "${voyager.outbox.poll-interval}")
  @Transactional
  public void relay() {
    var pending = outbox.lockUnpublished();
    if (pending.isEmpty()) {
      return;
    }
    rabbit.invoke(
        channel -> {
          pending.forEach(event -> send(channel, event));
          channel.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
          return null;
        });
    pending.forEach(event -> event.published(clock.instant()));
  }

  private void send(
      org.springframework.amqp.rabbit.core.RabbitOperations channel, JpaOutboxEvent event) {
    String envelope =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,\"occurredAt\":\"%s\",\"payload\":%s}"
            .formatted(
                event.getEventId(), event.getType(), event.getCreatedAt(), event.getPayload());
    // messaging-service và place-service có hàng kết quả riêng; type trong phong bì không đổi.
    String suffix =
        switch (event.getRequester()) {
          case MESSAGING_SERVICE -> ".messaging";
          case PLACE_SERVICE -> ".place";
          case null, default -> "";
        };
    channel.send(
        EXCHANGE,
        event.getType() + suffix,
        MessageBuilder.withBody(envelope.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
            .build());
  }
}
