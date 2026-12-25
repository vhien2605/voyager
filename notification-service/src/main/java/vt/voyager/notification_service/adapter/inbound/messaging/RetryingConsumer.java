package vt.voyager.notification_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Clock;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.notification_service.adapter.configuration.RetryProperties;

/**
 * Manual ack sau khi giao dịch đã commit. Xử lý lỗi thì gửi bản sao sang hàng chờ rồi mới ack, nên
 * consumer không bị chặn. Không dùng retry interceptor của Spring AMQP vì nó chờ ngay trên thread
 * consumer.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class RetryingConsumer {
  private static final String FIRST_FAILURE = "x-first-failure";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final JsonMapper json;
  private final RabbitTemplate rabbit;
  private final RetryProperties retry;
  private final Clock clock;

  /** {@code parse} đọc hết message rồi trả về việc cần làm; lỗi lúc đọc là message hỏng. */
  void consume(
      Message message, Channel channel, String retryQueue, Function<JsonNode, Runnable> parse)
      throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    Runnable work;
    try {
      work = parse.apply(json.readTree(message.getBody()));
    } catch (RuntimeException e) {
      // Không ghi nội dung message vào log.
      log.error("Event sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
      channel.basicNack(tag, false, false);
      return;
    }
    try {
      work.run();
      channel.basicAck(tag, false);
    } catch (RuntimeException e) {
      log.warn("Xử lý event lỗi: {}", e.getMessage());
      retryOrGiveUp(message, channel, retryQueue);
    }
  }

  private void retryOrGiveUp(Message message, Channel channel, String retryQueue)
      throws IOException {
    var properties = message.getMessageProperties();
    long tag = properties.getDeliveryTag();
    long now = clock.millis();
    Long header = properties.getHeader(FIRST_FAILURE);
    long firstFailure = header == null ? now : header;
    if (now - firstFailure >= retry.limit().toMillis()) {
      log.error("Bỏ cuộc với một event, chuyển DLQ");
      channel.basicNack(tag, false, false);
      return;
    }
    properties.setHeader(FIRST_FAILURE, firstFailure);
    properties.setExpiration(Long.toString(retry.delay().toMillis()));
    properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
    try {
      rabbit.invoke(
          operations -> {
            operations.send("", retryQueue, message);
            operations.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
            return null;
          });
    } catch (AmqpException e) {
      log.warn("Chưa gửi được vào hàng chờ thử lại: {}", e.getMessage());
      channel.basicNack(tag, false, true);
      return;
    }
    channel.basicAck(tag, false);
  }
}
