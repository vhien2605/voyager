package vt.voyager.notification_service.adapter.configuration;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** user-service khai giống hệt, để event không bị bỏ khi service này chưa chạy lần nào. */
@Configuration
public class MessagingConfig {
  public static final String QUEUE = "notification.q";

  @Bean
  Declarables notificationMessaging() {
    var exchange = new TopicExchange("voyager.user");
    Queue dead = QueueBuilder.durable(QUEUE + ".dlq").build();
    Queue queue =
        QueueBuilder.durable(QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(QUEUE + ".dlq")
            .build();
    return new Declarables(
        exchange, dead, queue, BindingBuilder.bind(queue).to(exchange).with("social.#"));
  }
}
