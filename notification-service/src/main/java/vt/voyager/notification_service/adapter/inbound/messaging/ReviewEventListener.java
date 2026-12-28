package vt.voyager.notification_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import vt.voyager.notification_service.adapter.configuration.MessagingConfig;
import vt.voyager.notification_service.adapter.inbound.facade.ReviewEventFacade;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReviewEventListener {
  private final ReviewEventFacade facade;
  private final RetryingConsumer events;

  @RabbitListener(queues = MessagingConfig.REVIEW_QUEUE, ackMode = "MANUAL")
  public void onEvent(Message message, Channel channel) throws IOException {
    events.consume(message, channel, MessagingConfig.REVIEW_QUEUE + ".retry", this::parse);
  }

  /** Đọc hết các trường trước, để message hỏng không bị coi là lỗi xử lý. */
  private Runnable parse(JsonNode envelope) {
    UUID event = UUID.fromString(envelope.required("eventId").asString());
    Instant at = Instant.parse(envelope.required("occurredAt").asString());
    String type = envelope.required("type").asString();
    JsonNode it = envelope.required("payload");
    if (!"review.removed".equals(type)) {
      return () -> log.warn("Bỏ qua event loại chưa biết: {}", type);
    }
    UUID recipient = UUID.fromString(it.required("recipientId").asString());
    UUID place = UUID.fromString(it.required("placeId").asString());
    String placeName = it.required("placeName").asString();
    Instant reviewAt = Instant.parse(it.required("reviewAt").asString());
    return () -> facade.removed(event, at, recipient, place, placeName, reviewAt);
  }
}
