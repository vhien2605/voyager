package vt.voyager.messaging_service.adapter.outbound.messaging;

import com.mongodb.ReadConcern;
import jakarta.annotation.PreDestroy;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections;

/**
 * Phát outbox lên RabbitMQ; chỉ xoá dòng khi broker đã xác nhận. Bình thường được đánh thức ngay
 * sau commit; vòng quét định kỳ chỉ để vớt lại khi lần phát đó lỗi.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RabbitOutboxRelay {
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final MongoTemplate mongo;
  private final RabbitTemplate rabbit;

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
      fixedDelayString = "${voyager.outbox.poll-interval}")
  synchronized void relay() {
    // Lượt đánh thức và vòng quét chạy cùng lúc (phát trùng): synchronized, mỗi lúc một lượt.
    // MongoDB không có skip locked nên bản thứ hai của service có thể phát một event hai lần; nơi
    // nhận đã bỏ qua event lặp.
    try {
      while (relayBatch()) {
        // Phát tới khi hết hàng đợi.
      }
    } catch (RuntimeException e) {
      log.warn("Chưa phát được event, vòng quét sau sẽ phát lại: {}", e.getClass().getSimpleName());
    }
  }

  private boolean relayBatch() {
    // Chỉ phát event đã bền: đọc local thì MongoDB chết ngay sau commit là phát tin rồi mất tin.
    var oldest = new Query().with(Sort.by("createdAt")).limit(100);
    var pending =
        mongo.find(
            oldest.withReadConcern(ReadConcern.MAJORITY), Document.class, MongoCollections.OUTBOX);
    if (pending.isEmpty()) {
      return false;
    }
    rabbit.invoke(
        channel -> {
          pending.forEach(
              it ->
                  channel.send(
                      ChatExchange.NAME,
                      it.getString("type"),
                      ChatExchange.envelope(
                          it.get("_id", UUID.class),
                          it.getString("type"),
                          it.get("createdAt", Date.class).toInstant(),
                          it.getString("payload"))));
          channel.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
          return null;
        });
    var sent = pending.stream().map(it -> it.get("_id", UUID.class)).toList();
    mongo.remove(new Query(Criteria.where("_id").in(sent)), MongoCollections.OUTBOX);
    return true;
  }
}
