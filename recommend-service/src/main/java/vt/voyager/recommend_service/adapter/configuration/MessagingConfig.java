package vt.voyager.recommend_service.adapter.configuration;

import java.time.Duration;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.config.ContainerCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(RetryProperties.class)
public class MessagingConfig {
  public static final String QUEUE = "recommend.messages.q";
  public static final String RETRY_QUEUE = QUEUE + ".retry";

  private static final Duration BATCH_WAIT = Duration.ofMillis(200);

  @Bean
  Declarables messageMessaging() {
    var exchange = new TopicExchange("voyager.messaging");
    Queue dead = QueueBuilder.durable(QUEUE + ".dlq").build();
    // Một consumer đang hoạt động: chạy nhiều bản thì vẫn chỉ một nơi ghi chỉ mục theo event.
    Queue queue =
        QueueBuilder.durable(QUEUE)
            .singleActiveConsumer()
            .deadLetterExchange("")
            .deadLetterRoutingKey(dead.getName())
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
        BindingBuilder.bind(queue).to(exchange).with("chat.message.created"),
        BindingBuilder.bind(queue).to(exchange).with("chat.message.changed"),
        BindingBuilder.bind(queue).to(exchange).with("search.conversation.removed"));
  }

  /** Gom lô tới đủ số hoặc 200 mili giây; Spring Boot không có thuộc tính cho thời gian này. */
  @Bean
  ContainerCustomizer<SimpleMessageListenerContainer> batchWait() {
    return container -> {
      container.setReceiveTimeout(BATCH_WAIT.toMillis());
      container.setBatchReceiveTimeout(BATCH_WAIT.toMillis());
    };
  }
}
