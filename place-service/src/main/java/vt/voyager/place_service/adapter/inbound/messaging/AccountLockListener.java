package vt.voyager.place_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.adapter.configuration.MessagingConfig;
import vt.voyager.place_service.adapter.inbound.facade.AccountLockFacade;

/**
 * Event khoá tài khoản chỉ mang mã: đọc lại trạng thái hiện tại nên trùng hay sai thứ tự vẫn đúng.
 * Manual ack sau khi commit; lỗi thì sang hàng chờ, không chặn event sau.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccountLockListener {
  private final AccountLockFacade accounts;
  private final EventRetry retry;
  private final JsonMapper json;

  @RabbitListener(queues = MessagingConfig.ACCOUNTS_QUEUE, ackMode = "MANUAL", concurrency = "1")
  public void onLockChanged(Message message, Channel channel) throws IOException {
    UUID user;
    try {
      user = parse(message);
    } catch (RuntimeException e) {
      // Không ghi nội dung message vào log.
      log.error("Event sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
      channel.basicNack(EventRetry.tag(message), false, false);
      return;
    }
    try {
      accounts.recheck(user);
    } catch (RuntimeException e) {
      log.warn("Chưa xử lý được event khoá tài khoản: {}", e.getClass().getSimpleName());
      retry.retryOrGiveUp(message, channel, MessagingConfig.ACCOUNTS_RETRY_QUEUE);
      return;
    }
    channel.basicAck(EventRetry.tag(message), false);
  }

  private UUID parse(Message message) {
    JsonNode envelope = json.readTree(message.getBody());
    if (!"user.lock.changed".equals(envelope.required("type").asString())) {
      throw new IllegalArgumentException("Loại event lạ");
    }
    return UUID.fromString(envelope.required("payload").required("userId").asString());
  }
}
