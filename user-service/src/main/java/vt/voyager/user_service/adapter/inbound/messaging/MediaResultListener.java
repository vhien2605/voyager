package vt.voyager.user_service.adapter.inbound.messaging;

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
import vt.voyager.user_service.adapter.configuration.MediaResultRetryProperties;
import vt.voyager.user_service.adapter.configuration.MessagingConfig;
import vt.voyager.user_service.adapter.inbound.facade.AvatarFacade;

/**
 * Manual ack. Ghi lỗi thì gửi bản sao sang hàng chờ rồi mới ack, nên consumer không bị chặn. Không
 * dùng retry interceptor của Spring AMQP vì nó chờ ngay trên thread consumer. Không có kết quả thất
 * bại nào để ghi thay, nên thử rất lâu rồi mới bỏ vào DLQ.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MediaResultListener {
  private static final String FIRST_FAILURE = "x-first-failure";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final AvatarFacade avatars;
  private final JsonMapper json;
  private final RabbitTemplate rabbit;
  private final MediaResultRetryProperties retry;
  private final Clock clock;

  @RabbitListener(queues = MessagingConfig.RESULTS_QUEUE, ackMode = "MANUAL")
  public void onResult(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    Result result;
    try {
      result = parse(json.readTree(message.getBody()));
    } catch (RuntimeException e) {
      // Không ghi nội dung message vào log.
      log.error("Kết quả ảnh sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
      channel.basicNack(tag, false, false);
      return;
    }
    try {
      apply(result);
      channel.basicAck(tag, false);
    } catch (RuntimeException e) {
      log.warn("Xử lý kết quả ảnh {} lỗi: {}", result.eventId(), e.getClass().getSimpleName());
      retryOrGiveUp(result, message, channel);
    }
  }

  private void apply(Result result) {
    if (result.reason() == null) {
      avatars.applyReady(
          result.eventId(),
          result.userId(),
          result.requestSeq(),
          result.assetId(),
          result.url512(),
          result.url128());
    } else {
      avatars.applyFailed(
          result.eventId(), result.userId(), result.requestSeq(), result.reason());
    }
  }

  private void retryOrGiveUp(Result result, Message message, Channel channel) throws IOException {
    var properties = message.getMessageProperties();
    long tag = properties.getDeliveryTag();
    long now = clock.millis();
    Long header = properties.getHeader(FIRST_FAILURE);
    long firstFailure = header == null ? now : header;
    if (now - firstFailure >= retry.limit().toMillis()) {
      log.error("Bỏ cuộc với kết quả ảnh {}, chuyển DLQ", result.eventId());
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

  private static Result parse(JsonNode envelope) {
    UUID eventId = UUID.fromString(envelope.required("eventId").asString());
    JsonNode payload = envelope.required("payload");
    UUID userId = UUID.fromString(payload.required("userId").asString());
    long seq = payload.required("requestSeq").asLong();
    if ("media.ready".equals(envelope.required("type").asString())) {
      return new Result(
          eventId,
          userId,
          seq,
          UUID.fromString(payload.required("assetId").asString()),
          payload.required("url512").asString(),
          payload.required("url128").asString(),
          null);
    }
    return new Result(
        eventId, userId, seq, null, null, null, payload.required("reason").asString());
  }

  /** {@code reason} khác null là kết quả thất bại. */
  private record Result(
      UUID eventId,
      UUID userId,
      long requestSeq,
      UUID assetId,
      String url512,
      String url128,
      String reason) {}
}
