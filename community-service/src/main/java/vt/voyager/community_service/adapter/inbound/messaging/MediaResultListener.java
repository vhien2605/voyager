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
import vt.voyager.community_service.adapter.configuration.MediaResultRetryProperties;
import vt.voyager.community_service.adapter.configuration.MessagingConfig;
import vt.voyager.community_service.adapter.inbound.facade.AttachmentFacade;
import vt.voyager.community_service.domain.value.AttachmentError;

/**
 * Manual ack sau khi giao dịch đã commit. Ghi lỗi thì gửi bản sao sang hàng chờ rồi mới ack, nên
 * consumer không bị chặn.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MediaResultListener {
  private static final String FIRST_FAILURE = "x-first-failure";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final AttachmentFacade attachments;
  private final JsonMapper json;
  private final RabbitTemplate rabbit;
  private final MediaResultRetryProperties retry;
  private final Clock clock;

  @RabbitListener(queues = MessagingConfig.RESULTS_QUEUE, ackMode = "MANUAL")
  public void onResult(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    Runnable work;
    try {
      work = parse(json.readTree(message.getBody()));
    } catch (RuntimeException e) {
      // Không ghi nội dung message vào log.
      log.error("Kết quả file sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
      channel.basicNack(tag, false, false);
      return;
    }
    try {
      work.run();
      channel.basicAck(tag, false);
    } catch (RuntimeException e) {
      log.warn("Xử lý kết quả file lỗi: {}", e.getClass().getSimpleName());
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
      log.error("Bỏ cuộc với một kết quả file, chuyển DLQ");
      channel.basicNack(tag, false, false);
      return;
    }
    properties.setHeader(FIRST_FAILURE, firstFailure);
    properties.setExpiration(Long.toString(retry.delay().toMillis()));
    properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
    try {
      rabbit.invoke(
          operations -> {
            operations.send("", MessagingConfig.RESULTS_RETRY_QUEUE, message);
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
    UUID eventId = id(envelope, "eventId");
    String type = envelope.required("type").asString();
    JsonNode it = envelope.required("payload");
    UUID attachment = id(it, "attachmentId");
    return switch (type) {
      case "media.attachment.ready" -> {
        UUID asset = id(it, "assetId");
        Integer width = number(it, "width");
        Integer height = number(it, "height");
        Integer duration = number(it, "durationMs");
        yield () ->
            attachments.ready(eventId, attachment, asset, width, height, duration);
      }
      case "media.attachment.failed" -> {
        var code = AttachmentError.valueOf(it.required("code").asString());
        yield () -> attachments.failed(eventId, attachment, code);
      }
      default -> throw new IllegalArgumentException("Loại event lạ");
    };
  }

  private static UUID id(JsonNode node, String field) {
    return UUID.fromString(node.required(field).asString());
  }

  private static Integer number(JsonNode node, String field) {
    JsonNode value = node.required(field);
    return value.isNull() ? null : value.intValue();
  }
}
