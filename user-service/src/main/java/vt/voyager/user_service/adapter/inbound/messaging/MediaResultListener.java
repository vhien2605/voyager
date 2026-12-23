package vt.voyager.user_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.user_service.adapter.inbound.facade.AvatarFacade;

/** Manual ack; thử lại có giới hạn rồi đẩy sang DLQ. */
@Slf4j
@Component
@RequiredArgsConstructor
public class MediaResultListener {
  private static final int ATTEMPTS = 5;

  private final AvatarFacade avatars;
  private final JsonMapper json;

  @RabbitListener(queues = "user.media-result.q", ackMode = "MANUAL")
  public void onResult(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
      try {
        handle(json.readTree(message.getBody()));
        channel.basicAck(tag, false);
        return;
      } catch (RuntimeException e) {
        log.warn("Xử lý kết quả ảnh lỗi, lần {}/{}: {}", attempt, ATTEMPTS, e.getMessage());
        pause(attempt);
      }
    }
    channel.basicNack(tag, false, false);
  }

  private void handle(JsonNode envelope) {
    JsonNode payload = envelope.required("payload");
    var eventId = UUID.fromString(envelope.required("eventId").asString());
    var userId = UUID.fromString(payload.required("userId").asString());
    long seq = payload.required("requestSeq").asLong();
    if ("media.ready".equals(envelope.required("type").asString())) {
      avatars.applyReady(
          eventId,
          userId,
          seq,
          UUID.fromString(payload.required("assetId").asString()),
          payload.required("url512").asString(),
          payload.required("url128").asString());
    } else {
      avatars.applyFailed(eventId, userId, seq, payload.required("reason").asString());
    }
  }

  private static void pause(int attempt) {
    try {
      Thread.sleep(200L * attempt);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
