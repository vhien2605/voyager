package vt.voyager.place_service.adapter.outbound.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;

/** Exchange của service này và phong bì chung của mọi event phát ra đó. */
final class PlaceExchange {
  static final String NAME = "voyager.place";

  private PlaceExchange() {}

  static Message envelope(UUID eventId, String type, Instant occurredAt, String payload) {
    String envelope =
        ("{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,\"occurredAt\":\"%s\","
                + "\"source\":\"place-service\",\"payload\":%s}")
            .formatted(eventId, type, occurredAt, payload);
    return MessageBuilder.withBody(envelope.getBytes(StandardCharsets.UTF_8))
        .setContentType("application/json")
        .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
        .build();
  }
}
