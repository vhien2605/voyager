package vt.voyager.media_worker.adapter.inbound.messaging;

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
import vt.voyager.media_worker.adapter.inbound.facade.MediaFacade;

/** Manual ack; thử lại có giới hạn rồi đẩy sang DLQ. */
@Slf4j
@Component
@RequiredArgsConstructor
public class MediaRequestListener {
  private static final int ATTEMPTS = 5;

  private final MediaFacade media;
  private final JsonMapper json;

  @RabbitListener(queues = "media.q", ackMode = "MANUAL")
  public void onRequest(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
      try {
        handle(json.readTree(message.getBody()));
        channel.basicAck(tag, false);
        return;
      } catch (RuntimeException e) {
        log.warn("Xử lý yêu cầu ảnh lỗi, lần {}/{}: {}", attempt, ATTEMPTS, e.getMessage());
        pause(attempt);
      }
    }
    channel.basicNack(tag, false, false);
  }

  private void handle(JsonNode envelope) {
    UUID eventId = UUID.fromString(envelope.required("eventId").asString());
    JsonNode payload = envelope.required("payload");
    if ("media.delete.requested".equals(envelope.required("type").asString())) {
      media.delete(eventId, UUID.fromString(payload.required("assetId").asString()));
    } else {
      media.process(
          eventId,
          UUID.fromString(payload.required("userId").asString()),
          payload.required("requestSeq").asLong(),
          payload.required("objectKey").asString());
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
