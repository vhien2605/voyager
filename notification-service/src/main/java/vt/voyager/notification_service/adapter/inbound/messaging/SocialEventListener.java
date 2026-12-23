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
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.notification_service.adapter.inbound.facade.SocialEventFacade;

/** Manual ack sau khi giao dịch đã commit; thử lại có giới hạn rồi đẩy sang DLQ. */
@Slf4j
@Component
@RequiredArgsConstructor
public class SocialEventListener {
  private static final int ATTEMPTS = 5;

  private final SocialEventFacade events;
  private final JsonMapper json;

  @RabbitListener(queues = "notification.q", ackMode = "MANUAL")
  public void onEvent(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
      try {
        handle(json.readTree(message.getBody()));
        channel.basicAck(tag, false);
        return;
      } catch (RuntimeException e) {
        log.warn("Xử lý event quan hệ lỗi, lần {}/{}: {}", attempt, ATTEMPTS, e.getMessage());
        pause(attempt);
      }
    }
    channel.basicNack(tag, false, false);
  }

  private void handle(JsonNode envelope) {
    UUID event = id(envelope, "eventId");
    Instant at = Instant.parse(envelope.required("occurredAt").asString());
    String type = envelope.required("type").asString();
    JsonNode it = envelope.required("payload");
    switch (type) {
      case "social.friend.requested" ->
          events.requested(event, at, id(it, "requestId"), id(it, "fromId"), id(it, "toId"));
      case "social.friend.request-closed" ->
          events.requestClosed(event, at, id(it, "requestId"), id(it, "fromId"), id(it, "toId"));
      case "social.friend.accepted" ->
          events.accepted(event, at, id(it, "requestId"), id(it, "fromId"), id(it, "toId"));
      case "social.friend.removed" ->
          events.removed(event, at, id(it, "userA"), id(it, "userB"));
      case "social.user.followed" ->
          events.followed(event, at, id(it, "followerId"), id(it, "followeeId"));
      case "social.user.blocked" ->
          events.blocked(event, at, id(it, "blockerId"), id(it, "blockedId"));
      default -> log.warn("Bỏ qua event loại chưa biết: {}", type);
    }
  }

  private static UUID id(JsonNode node, String field) {
    return UUID.fromString(node.required(field).asString());
  }

  private static void pause(int attempt) {
    try {
      Thread.sleep(200L * attempt);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
