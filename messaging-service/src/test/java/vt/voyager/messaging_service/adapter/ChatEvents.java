package vt.voyager.messaging_service.adapter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Một hàng đợi riêng của test, nghe mọi event chat.#, để không phụ thuộc hàng của service khác. */
class ChatEvents implements AutoCloseable {
  private final RabbitTemplate rabbit;
  private final JsonMapper json = JsonMapper.builder().build();
  private final String queue = "test.chat." + UUID.randomUUID();
  private final List<JsonNode> seen = new ArrayList<>();

  ChatEvents(RabbitTemplate rabbit) {
    this.rabbit = rabbit;
    rabbit.execute(
        channel -> {
          channel.exchangeDeclare("voyager.messaging", "topic", true);
          // Bền, để còn nguyên khi broker ngừng rồi chạy lại.
          channel.queueDeclare(queue, true, false, false, null);
          channel.queueBind(queue, "voyager.messaging", "chat.#");
          return null;
        });
  }

  /** Mọi event đã tới của cuộc trò chuyện này, theo thứ tự tới. */
  List<JsonNode> of(String conversation) {
    for (var message = rabbit.receive(queue); message != null; message = rabbit.receive(queue)) {
      seen.add(json.readTree(message.getBody()));
    }
    return seen.stream()
        .filter(it -> it.path("payload").path("conversationId").asString("").equals(conversation))
        .toList();
  }

  List<JsonNode> of(String conversation, String type) {
    return of(conversation).stream().filter(it -> it.path("type").asString().equals(type)).toList();
  }

  @Override
  public void close() {
    rabbit.execute(channel -> channel.queueDelete(queue));
  }
}
