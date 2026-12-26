package vt.voyager.messaging_service.adapter.configuration;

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
@EnableConfigurationProperties({RetryProperties.class, MediaResultRetryProperties.class})
public class MessagingConfig {
  public static final String QUEUE = "messaging.social.q";
  public static final String RETRY_QUEUE = QUEUE + ".retry";
  public static final String RESULTS_QUEUE = "messaging.media-result.q";
  public static final String RESULTS_RETRY_QUEUE = RESULTS_QUEUE + ".retry";
  private static final String EXCHANGE = "voyager.messaging";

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
    var exchange = new TopicExchange(EXCHANGE);
    // Tín hiệu cũ quá 60 giây là vô ích (client nối lại thì tự lấy), nên không có DLQ.
    Queue queue = QueueBuilder.durable("notification.chat.q").ttl(60_000).build();
    return new Declarables(
        exchange, queue, BindingBuilder.bind(queue).to(exchange).with("chat.#"));
  }

  /**
   * Hàng của recommend-service, khai y hệt bên đó: event nằm chờ cả khi bên đó chưa chạy lần nào.
   * Hàng thử lại và DLQ do bên nhận khai.
   */
  @Bean
  Declarables searchMessaging() {
    var exchange = new TopicExchange(EXCHANGE);
    Queue queue =
        QueueBuilder.durable("recommend.messages.q")
            .singleActiveConsumer()
            .deadLetterExchange("")
            .deadLetterRoutingKey("recommend.messages.q.dlq")
            .build();
    return new Declarables(
        exchange,
        queue,
        BindingBuilder.bind(queue).to(exchange).with("chat.message.created"),
        BindingBuilder.bind(queue).to(exchange).with("chat.message.changed"),
        BindingBuilder.bind(queue).to(exchange).with("search.conversation.removed"));
  }

  /**
   * Hàng nhận kết quả của media-worker, và hàng việc của nó khai giống hệt bên đó: yêu cầu gửi khi
   * worker chưa chạy không bị bỏ. Kết quả cho service này có đuôi {@code .messaging} (ADR-003).
   */
  @Bean
  Declarables attachmentMessaging() {
    var requests = new TopicExchange(EXCHANGE);
    var results = new TopicExchange("voyager.media");
    Queue resultsDead = QueueBuilder.durable(RESULTS_QUEUE + ".dlq").build();
    Queue resultsQueue =
        QueueBuilder.durable(RESULTS_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(resultsDead.getName())
            .build();
    // Không có consumer: message nằm đây tới khi hết hạn thì broker trả về hàng kết quả.
    Queue retry =
        QueueBuilder.durable(RESULTS_RETRY_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(RESULTS_QUEUE)
            .build();
    Queue workDead = QueueBuilder.durable("media.q.dlq").build();
    Queue work =
        QueueBuilder.durable("media.q")
            .deadLetterExchange("")
            .deadLetterRoutingKey(workDead.getName())
            .build();
    // Video xử lý lâu nên có hàng riêng; media-worker khai đúng như thế này.
    Queue videoDead = QueueBuilder.durable("media.video.q.dlq").build();
    Queue video =
        QueueBuilder.durable("media.video.q")
            .deadLetterExchange("")
            .deadLetterRoutingKey(videoDead.getName())
            .build();
    return new Declarables(
        requests,
        results,
        resultsDead,
        resultsQueue,
        retry,
        workDead,
        work,
        videoDead,
        video,
        BindingBuilder.bind(video).to(requests).with("media.attachment.video.requested"),
        BindingBuilder.bind(resultsQueue).to(results).with("media.attachment.ready.messaging"),
        BindingBuilder.bind(resultsQueue).to(results).with("media.attachment.failed.messaging"),
        BindingBuilder.bind(work).to(requests).with("media.attachment.image.requested"),
        BindingBuilder.bind(work).to(requests).with("media.delete.requested"));
  }
}
