package vt.voyager.place_service.adapter.configuration;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableConfigurationProperties(RetryProperties.class)
public class MessagingConfig {
  public static final String ACCOUNTS_QUEUE = "place.accounts.q";
  public static final String ACCOUNTS_RETRY_QUEUE = ACCOUNTS_QUEUE + ".retry";

  @Bean
  TopicExchange placeExchange() {
    return new TopicExchange("voyager.place");
  }

  /** Một consumer đang hoạt động: event của cùng một người được xử lý lần lượt (ADR-002). */
  @Bean
  Declarables accountMessaging() {
    var exchange = new TopicExchange("voyager.user");
    Queue dead = QueueBuilder.durable(ACCOUNTS_QUEUE + ".dlq").build();
    Queue queue =
        QueueBuilder.durable(ACCOUNTS_QUEUE)
            .singleActiveConsumer()
            .deadLetterExchange("")
            .deadLetterRoutingKey(dead.getName())
            .build();
    // Không có consumer: message nằm đây tới khi hết hạn thì broker trả về hàng việc.
    Queue retry =
        QueueBuilder.durable(ACCOUNTS_RETRY_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(ACCOUNTS_QUEUE)
            .build();
    return new Declarables(
        exchange,
        dead,
        queue,
        retry,
        BindingBuilder.bind(queue).to(exchange).with("user.lock.changed"));
  }

  /**
   * Bộ lịch riêng của phần đánh giá (outbox, soát và dọn): {@code taskScheduler} chỉ có một luồng và
   * đang tải ảnh địa điểm, có thể giữ rất lâu.
   */
  @Bean
  ThreadPoolTaskScheduler reviewTaskScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(2);
    scheduler.setThreadNamePrefix("review-");
    return scheduler;
  }
}
