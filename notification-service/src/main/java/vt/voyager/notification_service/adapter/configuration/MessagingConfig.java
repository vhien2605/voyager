package vt.voyager.notification_service.adapter.configuration;

import java.util.ArrayList;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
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
  public static final String POST_QUEUE = "notification.post.q";
  public static final String CHAT_QUEUE = "notification.chat.q";
  public static final String REVIEW_QUEUE = "notification.review.q";

  @Bean
  Declarables notificationMessaging() {
    var exchange = new TopicExchange("voyager.user");
    return durable(exchange, QUEUE, "social.#");
  }

  /** community-service khai y hệt hàng này, nên event không mất khi service này chưa chạy lần nào. */
  @Bean
  Declarables postMessaging() {
    var exchange = new TopicExchange("voyager.community");
    return durable(
        exchange,
        POST_QUEUE,
        "post.reaction.changed",
        "post.comment.created",
        "post.comment.deleted",
        "post.mentioned",
        "post.content.removed");
  }

  /** place-service khai y hệt hàng này. */
  @Bean
  Declarables reviewMessaging() {
    return durable(new TopicExchange("voyager.place"), REVIEW_QUEUE, "review.removed");
  }

  /** Hàng bền kèm hàng chờ thử lại và DLQ. */
  private static Declarables durable(TopicExchange exchange, String name, String... keys) {
    Queue queue =
        QueueBuilder.durable(name)
            .deadLetterExchange("")
            .deadLetterRoutingKey(name + ".dlq")
            .build();
    // Không có consumer: message nằm đây tới khi hết hạn thì broker trả về hàng việc.
    Queue retry =
        QueueBuilder.durable(name + ".retry")
            .deadLetterExchange("")
            .deadLetterRoutingKey(name)
            .build();
    var declared = new ArrayList<Declarable>();
    declared.add(exchange);
    declared.add(QueueBuilder.durable(name + ".dlq").build());
    declared.add(queue);
    declared.add(retry);
    for (String key : keys) {
      declared.add(BindingBuilder.bind(queue).to(exchange).with(key));
    }
    return new Declarables(declared);
  }

  /** Ngoại lệ của ADR-002: không DLQ, không thử lại; tín hiệu quá một phút là vô dụng. */
  @Bean
  Declarables chatMessaging() {
    var exchange = new TopicExchange("voyager.community");
    // Tín hiệu tin nhắn nay đến từ messaging-service.
    var messaging = new TopicExchange("voyager.messaging");
    Queue queue = QueueBuilder.durable(CHAT_QUEUE).ttl(60_000).build();
    return new Declarables(
        exchange,
        messaging,
        queue,
        BindingBuilder.bind(queue).to(messaging).with("chat.#"),
        BindingBuilder.bind(queue).to(exchange).with("chat.#"),
        BindingBuilder.bind(queue).to(exchange).with("signal.#"));
  }
}
