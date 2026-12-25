package vt.voyager.community_service.adapter.configuration;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(RetryProperties.class)
public class MessagingConfig {
  public static final String QUEUE = "community.social.q";
  public static final String RETRY_QUEUE = QUEUE + ".retry";

  @Bean
  Declarables socialMessaging() {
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
        exchange,
        dead,
        queue,
        retry,
        BindingBuilder.bind(queue).to(exchange).with("social.friend.removed"),
        BindingBuilder.bind(queue).to(exchange).with("social.user.blocked"));
  }

  /** Khai cả queue của notification-service, để tín hiệu không bị bỏ khi bên đó chưa từng chạy. */
  @Bean
  Declarables chatMessaging() {
    var exchange = new TopicExchange("voyager.community");
    // Tín hiệu cũ quá 60 giây là vô ích (client nối lại thì tự lấy), nên không có DLQ.
    Queue queue = QueueBuilder.durable("notification.chat.q").ttl(60_000).build();
    return new Declarables(
        exchange, queue, BindingBuilder.bind(queue).to(exchange).with("chat.#"));
  }
}
