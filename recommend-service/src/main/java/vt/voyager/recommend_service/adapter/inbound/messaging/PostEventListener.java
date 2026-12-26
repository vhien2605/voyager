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
import vt.voyager.recommend_service.adapter.inbound.facade.PostSyncFacade;

/** Event chỉ mang mã bài: tới 100 event hoặc 200 mili giây thành một lượt hỏi, một lượt ghi. */
@Slf4j
@Component
@RequiredArgsConstructor
public class PostEventListener {
  private record Received(Message message, PostSyncFacade.Change change) {}

  private final PostSyncFacade posts;
  private final EventRetry retry;
  private final JsonMapper json;

  @RabbitListener(queues = MessagingConfig.POSTS_QUEUE, ackMode = "MANUAL")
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
      posts.refresh(events.stream().map(Received::change).toList());
    } catch (RuntimeException e) {
      log.warn("Chưa xử lý được {} event: {}", events.size(), e.getClass().getSimpleName());
      for (var event : events) {
        if (retry.retryOrGiveUp(event.message(), channel, MessagingConfig.POSTS_RETRY_QUEUE)) {
          posts.requestReread();
        }
      }
      return;
    }
    for (var event : events) {
      channel.basicAck(EventRetry.tag(event.message()), false);
    }
  }

  private PostSyncFacade.Change parse(Message message) {
    JsonNode envelope = json.readTree(message.getBody());
    String type = envelope.required("type").asString();
    JsonNode payload = envelope.required("payload");
    UUID postId = UUID.fromString(payload.required("postId").asString());
    return switch (type) {
      // Chỉ event này được xoá bản sao của bài không còn.
      case "post.index.changed" -> {
        JsonNode version = payload.required("version");
        if (!version.isIntegralNumber()) {
          throw new IllegalArgumentException("version không phải số nguyên");
        }
        yield new PostSyncFacade.Change(postId, version.longValue());
      }
      case "post.reaction.changed", "post.comment.created", "post.comment.deleted" ->
          new PostSyncFacade.Change(postId, null);
      default -> throw new IllegalArgumentException("Loại event lạ");
    };
  }
}
