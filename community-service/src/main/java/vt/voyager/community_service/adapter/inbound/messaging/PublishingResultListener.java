package vt.voyager.community_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Clock;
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
import vt.voyager.community_service.adapter.configuration.PublishingRetryProperties;
import vt.voyager.community_service.adapter.configuration.MessagingConfig;
import vt.voyager.community_service.adapter.inbound.facade.PublishingFacade;

/**
 * Kết quả lập chỉ mục của recommend-service. Manual ack sau khi giao dịch đã commit; ghi lỗi (kể cả
 * chờ khoá quá lâu) thì thử lại sau 1 giây qua hàng chờ.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PublishingResultListener {
  private static final String FIRST_FAILURE = "x-first-failure";
  private static final long CONFIRM_TIMEOUT_MS = 5_000;

  private final PublishingFacade publishing;
  private final JsonMapper json;
  private final RabbitTemplate rabbit;
  private final PublishingRetryProperties retry;
  private final Clock clock;

  @RabbitListener(queues = MessagingConfig.PUBLISHING_QUEUE, ackMode = "MANUAL")
  public void onResult(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    Runnable work;
    try {
      work = parse(json.readTree(message.getBody()));
    } catch (RuntimeException e) {
      // Không ghi nội dung message vào log.
      log.error("Kết quả lập chỉ mục sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
      channel.basicNack(tag, false, false);
      return;
    }
    try {
      work.run();
      channel.basicAck(tag, false);
    } catch (RuntimeException e) {
      log.warn("Xử lý kết quả lập chỉ mục lỗi: {}", e.getClass().getSimpleName());
      retryOrGiveUp(message, channel);
    }
  }

  private void retryOrGiveUp(Message message, Channel channel) throws IOException {
    var properties = message.getMessageProperties();
    long tag = properties.getDeliveryTag();
    long now = clock.millis();
    Long header = properties.getHeader(FIRST_FAILURE);
    long firstFailure = header == null ? now : header;
    if (now - firstFailure >= retry.limit().toMillis()) {
      log.error("Bỏ cuộc với một kết quả lập chỉ mục, chuyển DLQ");
      channel.basicNack(tag, false, false);
      return;
    }
    properties.setHeader(FIRST_FAILURE, firstFailure);
    properties.setExpiration(Long.toString(retry.delay().toMillis()));
    properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
    try {
      rabbit.invoke(
          operations -> {
            operations.send("", MessagingConfig.PUBLISHING_RETRY_QUEUE, message);
            operations.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
            return null;
          });
    } catch (AmqpException e) {
      log.warn("Chưa gửi được vào hàng chờ thử lại: {}", e.getMessage());
      channel.basicNack(tag, false, true);
      return;
    }
    channel.basicAck(tag, false);
  }

  /** Đọc hết các trường trước, để message hỏng không bị coi là lỗi xử lý. */
  private Runnable parse(JsonNode envelope) {
    String type = envelope.required("type").asString();
    JsonNode it = envelope.required("payload");
    UUID post = UUID.fromString(it.required("postId").asString());
    JsonNode version = it.required("version");
    if (!version.isIntegralNumber()) {
      throw new IllegalArgumentException("version hỏng");
    }
    boolean indexed =
        switch (type) {
          case "post.index.completed" -> true;
          case "post.index.rejected" -> false;
          default -> throw new IllegalArgumentException("Loại event lạ");
        };
    return () -> publishing.answer(post, version.longValue(), indexed);
  }
}
