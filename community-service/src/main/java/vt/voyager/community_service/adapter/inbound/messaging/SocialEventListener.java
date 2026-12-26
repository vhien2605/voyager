package vt.voyager.community_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.community_service.adapter.configuration.MessagingConfig;
import vt.voyager.community_service.adapter.configuration.RetryProperties;
import vt.voyager.community_service.adapter.inbound.facade.SocialEventFacade;

/**
 * Manual ack sau khi giao dịch đã commit. Xử lý lỗi thì gửi bản sao sang hàng chờ rồi mới ack, nên
 * consumer không bị chặn. Không dùng retry interceptor của Spring AMQP vì nó chờ ngay trên thread
 * consumer.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SocialEventListener {
  private static final String FIRST_FAILURE = "x-first-failure";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final SocialEventFacade events;
  private final JsonMapper json;
  private final RabbitTemplate rabbit;
  private final RetryProperties retry;
  private final Clock clock;

  @RabbitListener(queues = MessagingConfig.QUEUE, ackMode = "MANUAL")
  public void onEvent(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    Runnable work;
    try {
      work = parse(json.readTree(message.getBody()));
    } catch (RuntimeException e) {
      // Không ghi nội dung message vào log.
      log.error("Event quan hệ sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
      channel.basicNack(tag, false, false);
      return;
    }
    try {
      work.run();
      channel.basicAck(tag, false);
    } catch (RuntimeException e) {
      log.warn("Xử lý event quan hệ lỗi: {}", e.getMessage());
      retryOrGiveUp(message, channel);
    }
  }

  private void retryOrGiveUp(Message message, Channel channel) throws IOException {
    var properties = message.getMessageProperties();
    long tag = properties.getDeliveryTag();
    long now = clock.millis();
    Long header = properties.getHeader(FIRST_FAILURE);
    long firstFailure = header == null ? now : header;
    if (now - firstFailure >= retry.limit().toMillis()) {
      log.error("Bỏ cuộc với một event quan hệ, chuyển DLQ");
      channel.basicNack(tag, false, false);
      return;
    }
    properties.setHeader(FIRST_FAILURE, firstFailure);
    properties.setExpiration(Long.toString(retry.delay().toMillis()));
    properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
    try {
      rabbit.invoke(
          operations -> {
            operations.send("", MessagingConfig.RETRY_QUEUE, message);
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

  /** Đọc hết các trường trước, để message hỏng không bị coi là lỗi xử lý. */
  private Runnable parse(JsonNode envelope) {
    String type = envelope.required("type").asString();
    JsonNode it = envelope.required("payload");
    return switch (type) {
      case "social.friend.accepted" -> {
        UUID from = id(it, "fromId");
        UUID to = id(it, "toId");
        yield () -> events.relationshipBegan(from, to);
      }
      case "social.user.followed" -> {
        UUID follower = id(it, "followerId");
        UUID followee = id(it, "followeeId");
        yield () -> events.relationshipBegan(follower, followee);
      }
      case "social.friend.removed" -> {
        UUID one = id(it, "userA");
        UUID other = id(it, "userB");
        yield () -> events.relationshipEnded(one, other);
      }
      case "social.user.blocked" -> {
        UUID blocker = id(it, "blockerId");
        UUID blocked = id(it, "blockedId");
        yield () -> events.relationshipEnded(blocker, blocked);
      }
      default -> () -> log.warn("Bỏ qua event loại chưa biết: {}", type);
    };
  }

  private static UUID id(JsonNode node, String field) {
    return UUID.fromString(node.required(field).asString());
  }
}
