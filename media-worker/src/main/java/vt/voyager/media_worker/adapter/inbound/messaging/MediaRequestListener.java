package vt.voyager.media_worker.adapter.inbound.messaging;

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
import vt.voyager.media_worker.adapter.configuration.MessagingConfig;
import vt.voyager.media_worker.adapter.configuration.RetryProperties;
import vt.voyager.media_worker.adapter.inbound.facade.MediaFacade;
import vt.voyager.media_worker.domain.exception.ProcessingStoppedException;
import vt.voyager.media_worker.domain.value.Requester;

/**
 * Manual ack. Lỗi hạ tầng thì gửi bản sao sang hàng chờ rồi mới ack, nên consumer không bị chặn.
 * Không dùng retry interceptor của Spring AMQP vì nó chờ ngay trên thread consumer.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MediaRequestListener {
  private static final String FIRST_FAILURE = "x-first-failure";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final MediaFacade media;
  private final JsonMapper json;
  private final RabbitTemplate rabbit;
  private final RetryProperties retry;
  private final Clock clock;

  /** Ảnh đại diện vẫn làm lần lượt như khi chỉ có một consumer; consumer kia dành cho ảnh chat. */
  private final Object avatarTurn = new Object();

  @RabbitListener(queues = MessagingConfig.WORK_QUEUE, ackMode = "MANUAL")
  public void onRequest(Message message, Channel channel) throws IOException {
    handle(message, channel, MessagingConfig.RETRY_QUEUE);
  }

  /** Mỗi lúc một video (mặc định), tách hàng nên không chặn ảnh. */
  @RabbitListener(
      queues = MessagingConfig.VIDEO_QUEUE,
      ackMode = "MANUAL",
      concurrency = "${MEDIA_VIDEO_CONCURRENCY:1}")
  public void onVideoRequest(Message message, Channel channel) throws IOException {
    handle(message, channel, MessagingConfig.VIDEO_RETRY_QUEUE);
  }

  private void handle(Message message, Channel channel, String retryQueue) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    Request request;
    try {
      request = parse(json.readTree(message.getBody()));
    } catch (RuntimeException e) {
      // Không ghi nội dung message vào log.
      log.error("Yêu cầu xử lý file sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
      channel.basicNack(tag, false, false);
      return;
    }
    try {
      if (request.assetId() != null) {
        media.delete(request.eventId(), request.assetId());
      } else if (request.video()) {
        media.processVideo(
            request.eventId(),
            request.attachmentId(),
            request.userId(),
            request.objectKey(),
            request.requester());
      } else if (request.attachmentId() != null) {
        media.processAttachment(
            request.eventId(),
            request.attachmentId(),
            request.userId(),
            request.objectKey(),
            request.requester());
      } else {
        synchronized (avatarTurn) {
          media.process(
              request.eventId(), request.userId(), request.requestSeq(), request.objectKey());
        }
      }
      channel.basicAck(tag, false);
    } catch (ProcessingStoppedException e) {
      // Không ack: đóng channel thì message quay về hàng. Nack lúc này sẽ được giao lại ngay.
      log.info("Đang dừng, yêu cầu {} trả về hàng", request.eventId());
    } catch (RuntimeException e) {
      log.warn("Yêu cầu xử lý file {} lỗi: {}", request.eventId(), e.getMessage());
      retryOrGiveUp(request, message, channel, retryQueue);
    }
  }

  private void retryOrGiveUp(
      Request request, Message message, Channel channel, String retryQueue) throws IOException {
    var properties = message.getMessageProperties();
    long tag = properties.getDeliveryTag();
    long now = clock.millis();
    Long header = properties.getHeader(FIRST_FAILURE);
    long firstFailure = header == null ? now : header;
    if (now - firstFailure >= retry.limit().toMillis() && giveUp(request)) {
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

  /** false nếu chưa ghi được kết quả thất bại, khi đó phải thử tiếp chứ không bỏ. */
  private boolean giveUp(Request request) {
    try {
      if (request.attachmentId() != null) {
        media.abandonAttachment(
            request.eventId(),
            request.attachmentId(),
            request.userId(),
            request.objectKey(),
            request.requester());
      } else if (request.assetId() == null) {
        media.abandon(
            request.eventId(), request.userId(), request.requestSeq(), request.objectKey());
      }
    } catch (RuntimeException e) {
      log.warn("Chưa ghi được thất bại của {}: {}", request.eventId(), e.getMessage());
      return false;
    }
    log.error("Bỏ cuộc với yêu cầu xử lý file {}, chuyển DLQ", request.eventId());
    return true;
  }

  private static Request parse(JsonNode envelope) {
    UUID eventId = UUID.fromString(envelope.required("eventId").asString());
    JsonNode payload = envelope.required("payload");
    String type = envelope.required("type").asString();
    Requester requester = requester(envelope.path("source").asString(""));
    if ("media.delete.requested".equals(type)) {
      UUID assetId = UUID.fromString(payload.required("assetId").asString());
      return new Request(eventId, assetId, null, null, 0, null, false, requester);
    }
    boolean video = "media.attachment.video.requested".equals(type);
    if (video || "media.attachment.image.requested".equals(type)) {
      return new Request(
          eventId,
          null,
          UUID.fromString(payload.required("attachmentId").asString()),
          UUID.fromString(payload.required("ownerId").asString()),
          0,
          payload.required("objectKey").asString(),
          video,
          requester);
    }
    return new Request(
        eventId,
        null,
        null,
        UUID.fromString(payload.required("userId").asString()),
        payload.required("requestSeq").asLong(),
        payload.required("objectKey").asString(),
        false,
        requester);
  }

  /** Vắng mặt là community-service; nơi lạ thì không đoán, message vào DLQ. */
  private static Requester requester(String source) {
    return switch (source) {
      case "", "community-service" -> Requester.COMMUNITY_SERVICE;
      case "messaging-service" -> Requester.MESSAGING_SERVICE;
      case "place-service" -> Requester.PLACE_SERVICE;
      default -> throw new IllegalArgumentException("source lạ");
    };
  }

  /**
   * {@code assetId} khác null là yêu cầu xoá; {@code attachmentId} khác null là file của tin nhắn,
   * khi đó {@code userId} là chủ file.
   */
  private record Request(
      UUID eventId,
      UUID assetId,
      UUID attachmentId,
      UUID userId,
      long requestSeq,
      String objectKey,
      boolean video,
      Requester requester) {}
}
