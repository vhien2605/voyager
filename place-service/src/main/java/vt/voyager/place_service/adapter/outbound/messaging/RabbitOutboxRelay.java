package vt.voyager.place_service.adapter.outbound.messaging;

import jakarta.annotation.PreDestroy;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Phát outbox lên RabbitMQ; chỉ xoá dòng khi broker đã xác nhận. Bình thường được đánh thức ngay
 * sau commit; vòng quét định kỳ chỉ để vớt lại khi lần phát đó lỗi.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RabbitOutboxRelay {
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private record Pending(UUID eventId, String type, String payload, OffsetDateTime createdAt) {}

  private final JdbcClient jdbc;
  private final RabbitTemplate rabbit;
  private final TransactionTemplate transaction;

  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(Thread.ofVirtual().name("outbox-relay").factory());
  private final AtomicBoolean woken = new AtomicBoolean();

  /** Không chờ kết quả. Nhiều lần gọi liền nhau gộp thành một lượt phát. */
  void wake() {
    if (woken.compareAndSet(false, true)) {
      worker.execute(
          () -> {
            // Hạ cờ trước khi đọc: event commit sau lúc này sẽ đánh thức thêm lượt nữa.
            woken.set(false);
            relay();
          });
    }
  }

  @PreDestroy
  void stop() {
    worker.close();
  }

  @Scheduled(
      initialDelayString = "${voyager.outbox.poll-interval}",
      fixedDelayString = "${voyager.outbox.poll-interval}",
      scheduler = "reviewTaskScheduler")
  void relay() {
    try {
      while (Boolean.TRUE.equals(transaction.execute(status -> relayBatch()))) {
        // Mỗi lô một giao dịch, phát tới khi hết hàng đợi.
      }
    } catch (RuntimeException e) {
      log.warn("Chưa phát được event, vòng quét sau sẽ phát lại: {}", e.getClass().getSimpleName());
    }
  }

  private boolean relayBatch() {
    // Lượt đánh thức và vòng quét chạy cùng lúc (phát trùng): for update skip locked. Giao dịch mở
    // tới khi broker xác nhận là ngoại lệ có chủ ý: chỉ ở luồng nền, tối đa hai kết nối.
    List<Pending> pending =
        jdbc.sql(
                "select event_id, type, payload, created_at from outbox_events"
                    + " order by created_at limit 100 for update skip locked")
            .query(Pending.class)
            .list();
    if (pending.isEmpty()) {
      return false;
    }
    rabbit.invoke(
        channel -> {
          pending.forEach(
              it ->
                  channel.send(
                      PlaceExchange.NAME,
                      it.type(),
                      PlaceExchange.envelope(
                          it.eventId(), it.type(), it.createdAt().toInstant(), it.payload())));
          channel.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
          return null;
        });
    jdbc.sql("delete from outbox_events where event_id in (:ids)")
        .param("ids", pending.stream().map(Pending::eventId).toList())
        .update();
    return true;
  }
}
