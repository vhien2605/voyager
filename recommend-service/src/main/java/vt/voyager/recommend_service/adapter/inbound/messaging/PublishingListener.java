package vt.voyager.recommend_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.recommend_service.adapter.configuration.MessagingConfig;
import vt.voyager.recommend_service.adapter.inbound.facade.PostSyncFacade;

/**
 * Lệnh của Saga, hàng và luồng riêng. Các lệnh đang chờ được nhận chung một lô để cùng một lượt hỏi
 * và ghi; lệnh hỏng sang hàng chờ, không chặn lệnh sau, tới hạn ghi trong lệnh thì bỏ.
 */
@Slf4j
@Component
public class PublishingListener {
  private static final String RETRIED = "x-retried";

  private record Received(Message message, PostSyncFacade.Command command) {}

  private final PostSyncFacade posts;
  private final EventRetry retry;
  private final JsonMapper json;
  private final Clock clock;
  private final Duration delay;

  PublishingListener(
      PostSyncFacade posts,
      EventRetry retry,
      JsonMapper json,
      Clock clock,
      @Value("${voyager.publishing.retry-delay}") Duration delay) {
    this.posts = posts;
    this.retry = retry;
    this.json = json;
    this.clock = clock;
    this.delay = delay;
  }

  @RabbitListener(queues = MessagingConfig.PUBLISHING_QUEUE, ackMode = "MANUAL")
  public void onCommands(List<Message> batch, Channel channel) throws IOException {
    var waiting = new ArrayList<Received>(batch.size());
    for (var message : batch) {
      try {
        JsonNode payload = json.readTree(message.getBody()).required("payload");
        UUID postId = UUID.fromString(payload.required("postId").asString());
        JsonNode version = payload.required("version");
        if (!version.isIntegralNumber()) {
          throw new IllegalArgumentException("version không phải số nguyên");
        }
        var deadline = Instant.parse(payload.required("deadline").asString());
        if (deadline.isAfter(clock.instant())) {
          Object retried = message.getMessageProperties().getHeader(RETRIED);
          waiting.add(
              new Received(
                  message,
                  new PostSyncFacade.Command(postId, version.longValue(), retried != null)));
        } else {
          // Quá hạn: community-service đã tự huỷ.
          channel.basicAck(EventRetry.tag(message), false);
        }
      } catch (RuntimeException e) {
        log.error("Lệnh sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
        channel.basicNack(EventRetry.tag(message), false, false);
      }
    }
    if (waiting.isEmpty()) {
      return;
    }
    var failed = posts.publish(waiting.stream().map(Received::command).toList());
    var unfinished = new HashSet<>(failed);
    for (int i = 0; i < waiting.size(); i++) {
      if (!unfinished.contains(i)) {
        channel.basicAck(EventRetry.tag(waiting.get(i).message()), false);
      }
    }
    if (!failed.isEmpty()) {
      log.warn("Chưa lập chỉ mục được {} bài, thử lại", failed.size());
    }
    for (int i : failed) {
      var message = waiting.get(i).message();
      message.getMessageProperties().setHeader(RETRIED, true);
      retry.later(message, channel, MessagingConfig.PUBLISHING_RETRY_QUEUE, delay);
    }
  }
}
