package vt.voyager.recommend_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.configuration.RetryProperties;

/** Gửi bản sao sang hàng chờ rồi mới ack; hết hạn thì broker trả về hàng việc. */
@Slf4j
@Component
@RequiredArgsConstructor
class EventRetry {
  private static final String FIRST_FAILURE = "x-first-failure";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final RabbitTemplate rabbit;
  private final RetryProperties retry;
  private final Clock clock;

  static long tag(Message message) {
    return message.getMessageProperties().getDeliveryTag();
  }

  /** Thử lại cho tới khi quá hạn kể từ lỗi đầu; trả true khi event vào DLQ. */
  boolean retryOrGiveUp(Message message, Channel channel, String retryQueue) throws IOException {
    var properties = message.getMessageProperties();
    long now = clock.millis();
    Long header = properties.getHeader(FIRST_FAILURE);
    long firstFailure = header == null ? now : header;
    if (now - firstFailure >= retry.limit().toMillis()) {
      // Lượt đối chiếu vẫn bù được.
      log.error("Bỏ cuộc với một event, chuyển DLQ");
      channel.basicNack(tag(message), false, false);
      return true;
    }
    properties.setHeader(FIRST_FAILURE, firstFailure);
    later(message, channel, retryQueue, retry.delay());
    return false;
  }

  void later(Message message, Channel channel, String retryQueue, Duration delay)
      throws IOException {
    var properties = message.getMessageProperties();
    properties.setExpiration(Long.toString(delay.toMillis()));
    properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
    try {
      rabbit.invoke(
          operations -> {
            operations.send("", retryQueue, message);
            operations.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
            return null;
          });
    } catch (AmqpException e) {
      log.warn("Chưa gửi được vào hàng chờ thử lại: {}", e.getClass().getSimpleName());
      channel.basicNack(tag(message), false, true);
      return;
    }
    channel.basicAck(tag(message), false);
  }
}
