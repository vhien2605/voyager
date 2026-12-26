package vt.voyager.notification_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.notification_service.adapter.configuration.MessagingConfig;
import vt.voyager.notification_service.adapter.inbound.facade.ChatSignalFacade;
import vt.voyager.notification_service.adapter.inbound.facade.ChatSignalFacade.ConversationSignal;
import vt.voyager.notification_service.adapter.inbound.facade.ChatSignalFacade.MessageSignal;
import vt.voyager.notification_service.adapter.inbound.facade.ChatSignalFacade.PostSignal;
import vt.voyager.notification_service.adapter.inbound.facade.ChatSignalFacade.Receipt;
import vt.voyager.notification_service.adapter.inbound.facade.ChatSignalFacade.ReceiptsSignal;

/**
 * Consumer riêng, nên event chuông đang kẹt không giữ tín hiệu chat. Ngoại lệ của ADR-002: lỗi thì
 * bỏ luôn, không hàng thử lại, không DLQ.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatSignalListener {
  private final ChatSignalFacade signals;
  private final JsonMapper json;

  @RabbitListener(queues = MessagingConfig.CHAT_QUEUE, ackMode = "MANUAL")
  public void onEvent(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    try {
      push(json.readTree(message.getBody()));
      channel.basicAck(tag, false);
    } catch (RuntimeException e) {
      // Không ghi nội dung message vào log.
      log.error("Bỏ event chat sai định dạng: {}", e.getClass().getSimpleName());
      channel.basicNack(tag, false, false);
    }
  }

  /** Đọc hết các trường trước khi đẩy; chỉ trường trong hợp đồng được chuyển tiếp. */
  private void push(JsonNode envelope) {
    String type = envelope.required("type").asString();
    switch (type) {
      case "chat.message.created" -> {
        var it = envelope.required("payload");
        send(it, "chat.message", new MessageSignal(id(it, "conversationId"), number(it, "seq")));
      }
      case "chat.message.changed" -> {
        var it = envelope.required("payload");
        send(it, "chat.changed", new MessageSignal(id(it, "conversationId"), number(it, "seq")));
      }
      case "chat.conversation.changed" -> {
        var it = envelope.required("payload");
        send(it, "chat.conversation", new ConversationSignal(id(it, "conversationId")));
      }
      case "chat.receipts.changed" -> {
        var it = envelope.required("payload");
        var receipts = new ArrayList<Receipt>();
        for (var one : array(it, "receipts")) {
          receipts.add(
              new Receipt(id(one, "userId"), number(one, "deliveredSeq"), number(one, "readSeq")));
        }
        send(it, "chat.receipts", new ReceiptsSignal(id(it, "conversationId"), receipts));
      }
      case "signal.post.changed" -> {
        var it = envelope.required("payload");
        var comment = it.path("commentId");
        send(
            it,
            "post.changed",
            new PostSignal(
                id(it, "postId"),
                comment.isNull() || comment.isMissingNode()
                    ? null
                    : UUID.fromString(comment.asString())));
      }
      default -> log.warn("Bỏ qua event chat loại chưa biết: {}", type);
    }
  }

  private void send(JsonNode payload, String type, Object data) {
    List<UUID> recipients = new ArrayList<>();
    for (var one : array(payload, "recipientIds")) {
      recipients.add(UUID.fromString(one.asString()));
    }
    signals.signal(recipients, type, data);
  }

  private static UUID id(JsonNode node, String field) {
    return UUID.fromString(node.required(field).asString());
  }

  private static long number(JsonNode node, String field) {
    JsonNode value = node.required(field);
    if (!value.isIntegralNumber()) {
      throw new IllegalArgumentException(field);
    }
    return value.longValue();
  }

  private static JsonNode array(JsonNode node, String field) {
    JsonNode value = node.required(field);
    if (!value.isArray()) {
      throw new IllegalArgumentException(field);
    }
    return value;
  }
}
