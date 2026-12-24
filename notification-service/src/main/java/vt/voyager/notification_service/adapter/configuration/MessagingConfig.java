package vt.voyager.notification_service.adapter.configuration;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * user-service và community-service khai giống hệt hàng của mình, để event không bị bỏ khi service
 * này chưa chạy lần nào.
 */
@Configuration
@EnableConfigurationProperties(RetryProperties.class)
public class MessagingConfig {
  public static final String QUEUE = "notification.q";
  public static final String RETRY_QUEUE = QUEUE + ".retry";
  public static final String CHAT_QUEUE = "notification.chat.q";

  @Bean
  Declarables notificationMessaging() {
    var exchange = new TopicExchange("voyager.user");
    Queue dead = QueueBuilder.durable(QUEUE + ".dlq").build();
    Queue queue =
        QueueBuilder.durable(QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(QUEUE + ".dlq")
            .build();
    // Không có consumer: message nằm đây tới khi hết hạn thì broker trả về hàng việc.
    Queue retry =
        QueueBuilder.durable(RETRY_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(QUEUE)
            .build();
    return new Declarables(
        exchange, dead, queue, retry, BindingBuilder.bind(queue).to(exchange).with("social.#"));
  }

  /** Ngoại lệ của ADR-002: không DLQ, không thử lại; tín hiệu quá một phút là vô dụng. */
  @Bean
  Declarables chatMessaging() {
    var exchange = new TopicExchange("voyager.community");
    Queue queue = QueueBuilder.durable(CHAT_QUEUE).ttl(60_000).build();
    return new Declarables(exchange, queue, BindingBuilder.bind(queue).to(exchange).with("chat.#"));
  }
}
