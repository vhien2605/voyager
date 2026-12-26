package vt.voyager.recommend_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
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
import vt.voyager.recommend_service.adapter.configuration.MessagingConfig;
import vt.voyager.recommend_service.adapter.configuration.RetryProperties;
import vt.voyager.recommend_service.adapter.inbound.facade.MessageSyncFacade;
import vt.voyager.recommend_service.domain.value.MessageRef;

/**
 * Nhận theo lô: các event tin liền nhau thành một lượt hỏi và ghi, thứ tự với event xoá nhóm được
 * giữ. Manual ack sau khi ghi xong; lỗi thì gửi bản sao sang hàng chờ rồi mới ack.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MessageEventListener {
  private static final String FIRST_FAILURE = "x-first-failure";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  /** Một trong {@code changed} hoặc {@code removed}. */
  private record Event(Message message, MessageRef changed, UUID removed) {}

  private final MessageSyncFacade messages;
  private final JsonMapper json;
  private final RabbitTemplate rabbit;
  private final RetryProperties retry;
  private final Clock clock;

  @RabbitListener(queues = MessagingConfig.QUEUE, ackMode = "MANUAL")
  public void onEvents(List<Message> batch, Channel channel) throws IOException {
    var events = new ArrayList<Event>(batch.size());
    for (var message : batch) {
      try {
        events.add(parse(message));
      } catch (RuntimeException e) {
        // Không ghi nội dung message vào log.
        log.error("Event sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
        channel.basicNack(tag(message), false, false);
      }
    }
    int done = 0;
    try {
      while (done < events.size()) {
        int end = apply(events, done);
        while (done < end) {
          channel.basicAck(tag(events.get(done++).message()), false);
        }
      }
    } catch (RuntimeException e) {
      // Phần còn lại của lô chờ cùng nhau, không thử từng cái rồi lại quá giờ từng cái.
      log.warn(
          "Chưa xử lý được {} event: {}", events.size() - done, e.getClass().getSimpleName());
      for (var event : events.subList(done, events.size())) {
        retryOrGiveUp(event.message(), channel);
      }
    }
  }

  /** Xử lý đoạn bắt đầu ở {@code from}; trả vị trí ngay sau đoạn đó. */
  private int apply(List<Event> events, int from) {
    var first = events.get(from);
    if (first.removed() != null) {
      messages.removeConversation(first.removed());
      return from + 1;
    }
    var changed = new ArrayList<MessageRef>();
    int end = from;
    while (end < events.size() && events.get(end).changed() != null) {
      changed.add(events.get(end++).changed());
    }
    messages.sync(changed);
    return end;
  }

  private void retryOrGiveUp(Message message, Channel channel) throws IOException {
    var properties = message.getMessageProperties();
    long now = clock.millis();
    Long header = properties.getHeader(FIRST_FAILURE);
    long firstFailure = header == null ? now : header;
    if (now - firstFailure >= retry.limit().toMillis()) {
      // Lượt đối chiếu vẫn bù được tin này.
      log.error("Bỏ cuộc với một event, chuyển DLQ");
      channel.basicNack(tag(message), false, false);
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
      log.warn("Chưa gửi được vào hàng chờ thử lại: {}", e.getClass().getSimpleName());
      channel.basicNack(tag(message), false, true);
      return;
    }
    channel.basicAck(tag(message), false);
  }

  /** Đọc hết các trường trước, để message hỏng không bị coi là lỗi xử lý. */
  private Event parse(Message message) {
    JsonNode envelope = json.readTree(message.getBody());
    String type = envelope.required("type").asString();
    JsonNode payload = envelope.required("payload");
    UUID conversation = UUID.fromString(payload.required("conversationId").asString());
    return switch (type) {
      case "chat.message.created", "chat.message.changed" -> {
        JsonNode seq = payload.required("seq");
        if (!seq.isIntegralNumber()) {
          throw new IllegalArgumentException("seq không phải số nguyên");
        }
        yield new Event(message, new MessageRef(conversation, seq.longValue()), null);
      }
      case "search.conversation.removed" -> new Event(message, null, conversation);
      default -> throw new IllegalArgumentException("Loại event lạ");
    };
  }

  private static long tag(Message message) {
    return message.getMessageProperties().getDeliveryTag();
  }
}
