package vt.voyager.place_service.adapter.outbound.messaging;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.adapter.configuration.MessagingConfig;
import vt.voyager.place_service.domain.port.AccountRecheckPort;
import vt.voyager.place_service.domain.value.UserId;

/** Gửi thẳng vào hàng khoá tài khoản, không qua outbox: mất thì lượt soát sau gửi lại. */
@Component
@RequiredArgsConstructor
public class RabbitAccountRecheckAdapter implements AccountRecheckPort {
  private final RabbitTemplate rabbit;
  private final JsonMapper json;

  @Override
  public void request(UserId user) {
    var body =
        json.writeValueAsBytes(
            Map.of("type", "user.lock.changed", "payload", Map.of("userId", user.value())));
    rabbit.send(
        "",
        MessagingConfig.ACCOUNTS_QUEUE,
        MessageBuilder.withBody(body).setDeliveryMode(MessageDeliveryMode.PERSISTENT).build());
  }
}
