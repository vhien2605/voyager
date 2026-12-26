package vt.voyager.recommend_service.adapter.outbound.messaging;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.recommend_service.adapter.configuration.MessagingConfig;
import vt.voyager.recommend_service.application.port.outbound.IndexReplyPort;
import vt.voyager.recommend_service.domain.value.IndexFailure;

/** Gửi kết quả kèm publisher confirm: chỉ sau đó lệnh mới được ack. */
@Component
@RequiredArgsConstructor
public class RabbitIndexReply implements IndexReplyPort {
  private static final long CONFIRM_TIMEOUT_MS = 2_000;

  private final RabbitTemplate rabbit;
  private final JsonMapper json;
  private final Clock clock;

  @Override
  public void completed(UUID postId, long version) {
    send("post.index.completed", Map.of("postId", postId, "version", version));
  }

  @Override
  public void rejected(UUID postId, long version, IndexFailure failure) {
    String reason = failure == IndexFailure.READ_ONLY ? "INDEX_READ_ONLY" : "INDEX_FAILED";
    send("post.index.rejected", Map.of("postId", postId, "version", version, "reason", reason));
  }

  private void send(String type, Map<String, Object> payload) {
    var envelope =
        Map.of(
            "eventId", UUID.randomUUID(),
            "type", type,
            "version", 1,
            "occurredAt", clock.instant().toString(),
            "source", "recommend-service",
            "payload", payload);
    var message =
        MessageBuilder.withBody(json.writeValueAsBytes(envelope))
            .setContentType(MessageProperties.CONTENT_TYPE_JSON)
            .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
            .build();
    rabbit.invoke(
        operations -> {
          operations.send(MessagingConfig.REPLY_EXCHANGE, type, message);
          operations.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
          return null;
        });
  }
}
