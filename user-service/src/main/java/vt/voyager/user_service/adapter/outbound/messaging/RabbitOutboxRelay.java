package vt.voyager.user_service.adapter.outbound.messaging;

import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaOutboxEvent;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataOutboxRepository;

/**
 * Phát outbox lên RabbitMQ; chỉ đánh dấu đã phát khi broker xác nhận. Bình thường được đánh thức
 * ngay sau commit; vòng quét định kỳ chỉ để vớt lại khi lần phát đó lỗi.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RabbitOutboxRelay {
  public static final String EXCHANGE = "voyager.user";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final SpringDataOutboxRepository outbox;
  private final RabbitTemplate rabbit;
  private final JsonMapper json;
  private final Clock clock;
  private final TransactionTemplate transaction;

  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(Thread.ofVirtual().name("outbox-relay").factory());
  private final AtomicBoolean woken = new AtomicBoolean();

  /** Không chờ kết quả. Nhiều lần gọi liền nhau gộp thành một lượt phát. */
  public void wake() {
    if (woken.compareAndSet(false, true)) {
      worker.execute(
          () -> {
            // Hạ cờ trước khi đọc: event commit sau lúc này sẽ đánh thức thêm lượt nữa.
            woken.set(false);
            try {
              relay();
            } catch (RuntimeException e) {
              log.warn("Chưa phát được event, vòng quét sau sẽ phát lại: {}", e.getMessage());
            }
          });
    }
  }

  @PreDestroy
  void stop() {
    worker.close();
  }

  @Scheduled(
      initialDelayString = "${voyager.outbox.poll-interval}",
      fixedDelayString = "${voyager.outbox.poll-interval}")
  public void relay() {
    while (Boolean.TRUE.equals(transaction.execute(status -> relayBatch()))) {
      // Mỗi lô một giao dịch, phát tới khi hết hàng đợi.
    }
  }

  private boolean relayBatch() {
    var pending = outbox.lockUnpublished();
    if (pending.isEmpty()) {
      return false;
    }
    rabbit.invoke(
        channel -> {
          pending.forEach(event -> send(channel, event));
          channel.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
          return null;
        });
    pending.forEach(event -> event.published(clock.instant()));
    return true;
  }

  private void send(
      org.springframework.amqp.rabbit.core.RabbitOperations channel, JpaOutboxEvent event) {
    String envelope =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,\"occurredAt\":\"%s\",\"payload\":%s}"
            .formatted(
                event.getEventId(), event.getType(), event.getCreatedAt(), event.getPayload());
    channel.send(
        EXCHANGE,
        event.getType(),
        MessageBuilder.withBody(envelope.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
            .build());
  }
}
