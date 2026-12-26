package vt.voyager.recommend_service.adapter.inbound.messaging;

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
import vt.voyager.recommend_service.adapter.configuration.MessagingConfig;
import vt.voyager.recommend_service.adapter.inbound.facade.PersonSyncFacade;

/** Event chỉ mang mã User: tới 100 event hoặc 200 mili giây thành một lượt hỏi, một lượt ghi. */
@Slf4j
@Component
@RequiredArgsConstructor
public class PersonEventListener {
  private record Received(Message message, UUID userId) {}

  private final PersonSyncFacade people;
  private final EventRetry retry;
  private final JsonMapper json;

  @RabbitListener(queues = MessagingConfig.PEOPLE_QUEUE, ackMode = "MANUAL")
  public void onEvents(List<Message> batch, Channel channel) throws IOException {
    var events = new ArrayList<Received>(batch.size());
    for (var message : batch) {
      try {
        events.add(new Received(message, parse(message)));
      } catch (RuntimeException e) {
        log.error("Event sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
        channel.basicNack(EventRetry.tag(message), false, false);
      }
    }
    if (events.isEmpty()) {
      return;
    }
    try {
      people.refresh(events.stream().map(Received::userId).toList());
    } catch (RuntimeException e) {
      log.warn("Chưa xử lý được {} event: {}", events.size(), e.getClass().getSimpleName());
      for (var event : events) {
        if (retry.retryOrGiveUp(event.message(), channel, MessagingConfig.PEOPLE_RETRY_QUEUE)) {
          people.requestReread();
        }
      }
      return;
    }
    for (var event : events) {
      channel.basicAck(EventRetry.tag(event.message()), false);
    }
  }

  private UUID parse(Message message) {
    JsonNode envelope = json.readTree(message.getBody());
    if (!"user.search.changed".equals(envelope.required("type").asString())) {
      throw new IllegalArgumentException("Loại event lạ");
    }
    return UUID.fromString(envelope.required("payload").required("userId").asString());
  }
}
