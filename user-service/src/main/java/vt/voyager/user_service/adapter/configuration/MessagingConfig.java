package vt.voyager.user_service.adapter.configuration;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(MediaResultRetryProperties.class)
public class MessagingConfig {
  public static final String RESULTS_QUEUE = "user.media-result.q";
  public static final String RETRY_QUEUE = RESULTS_QUEUE + ".retry";

  @Bean
  Declarables userMessaging() {
    var requests = new TopicExchange("voyager.user");
    var results = new TopicExchange("voyager.media");
    Queue dead = QueueBuilder.durable(RESULTS_QUEUE + ".dlq").build();
    Queue queue =
        QueueBuilder.durable(RESULTS_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(dead.getName())
            .build();
    Binding ready = BindingBuilder.bind(queue).to(results).with("media.ready");
    Binding failed = BindingBuilder.bind(queue).to(results).with("media.failed");
    // Queue việc của media-worker, khai giống hệt bên đó: yêu cầu gửi khi worker chưa chạy không bị bỏ.
    Queue workDead = QueueBuilder.durable("media.q.dlq").build();
    Queue work =
        QueueBuilder.durable("media.q")
            .deadLetterExchange("")
            .deadLetterRoutingKey(workDead.getName())
            .build();
    Binding upload = BindingBuilder.bind(work).to(requests).with("media.upload.requested");
    Binding delete = BindingBuilder.bind(work).to(requests).with("media.delete.requested");
    // Không có consumer: message nằm đây tới khi hết hạn thì broker trả về hàng kết quả.
    Queue retry =
        QueueBuilder.durable(RETRY_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(RESULTS_QUEUE)
            .build();
    return new Declarables(
        requests, results, dead, queue, retry, ready, failed, workDead, work, upload, delete);
  }

  /** Khai cả queue của notification-service, để event không bị bỏ khi bên đó chưa chạy lần nào. */
  @Bean
  Declarables notificationMessaging() {
    var exchange = new TopicExchange("voyager.user");
    Queue dead = QueueBuilder.durable("notification.q.dlq").build();
    Queue queue =
        QueueBuilder.durable("notification.q")
            .deadLetterExchange("")
            .deadLetterRoutingKey("notification.q.dlq")
            .build();
    return new Declarables(
        exchange, dead, queue, BindingBuilder.bind(queue).to(exchange).with("social.#"));
  }
}
