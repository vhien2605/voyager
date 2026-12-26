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
import vt.voyager.notification_service.adapter.inbound.facade.SocialEventFacade;

@Slf4j
@Component
@RequiredArgsConstructor
public class SocialEventListener {
  private final SocialEventFacade facade;
  private final RetryingConsumer events;

  @RabbitListener(queues = MessagingConfig.QUEUE, ackMode = "MANUAL")
  public void onEvent(Message message, Channel channel) throws IOException {
    events.consume(message, channel, MessagingConfig.RETRY_QUEUE, this::parse);
  }

  /** Đọc hết các trường trước, để message hỏng không bị coi là lỗi xử lý. */
  private Runnable parse(JsonNode envelope) {
    UUID event = id(envelope, "eventId");
    Instant at = Instant.parse(envelope.required("occurredAt").asString());
    String type = envelope.required("type").asString();
    JsonNode it = envelope.required("payload");
    return switch (type) {
      case "social.friend.requested" -> {
        UUID request = id(it, "requestId");
        UUID from = id(it, "fromId");
        UUID to = id(it, "toId");
        yield () -> facade.requested(event, at, request, from, to);
      }
      case "social.friend.request-closed" -> {
        UUID request = id(it, "requestId");
        UUID from = id(it, "fromId");
        UUID to = id(it, "toId");
        yield () -> facade.requestClosed(event, at, request, from, to);
      }
      case "social.friend.accepted" -> {
        UUID request = id(it, "requestId");
        UUID from = id(it, "fromId");
        UUID to = id(it, "toId");
        yield () -> facade.accepted(event, at, request, from, to);
      }
      case "social.friend.removed" -> {
        UUID one = id(it, "userA");
        UUID other = id(it, "userB");
        yield () -> facade.removed(event, at, one, other);
      }
      case "social.user.followed" -> {
        UUID follower = id(it, "followerId");
        UUID followee = id(it, "followeeId");
        yield () -> facade.followed(event, at, follower, followee);
      }
      case "social.user.blocked" -> {
        UUID blocker = id(it, "blockerId");
        UUID blocked = id(it, "blockedId");
        yield () -> facade.blocked(event, at, blocker, blocked);
      }
      default -> () -> log.warn("Bỏ qua event loại chưa biết: {}", type);
    };
  }

  private static UUID id(JsonNode node, String field) {
    return UUID.fromString(node.required(field).asString());
  }
}
