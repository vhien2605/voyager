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
@EnableConfigurationProperties({
  RetryProperties.class,
  MediaResultRetryProperties.class,
  PublishingRetryProperties.class
})
public class MessagingConfig {
  public static final String QUEUE = "community.social.q";
  public static final String RETRY_QUEUE = QUEUE + ".retry";
  public static final String RESULTS_QUEUE = "community.media-result.q";
  public static final String RESULTS_RETRY_QUEUE = RESULTS_QUEUE + ".retry";

  public static final String PUBLISHING_QUEUE = "community.publishing.q";
  public static final String PUBLISHING_RETRY_QUEUE = PUBLISHING_QUEUE + ".retry";

  /**
   * Saga đăng bài: hàng nhận kết quả của recommend-service, và hai hàng việc của nó khai y hệt bên
   * đó, để lệnh gửi khi nó chưa chạy không bị bỏ.
   */
  @Bean
  Declarables publishingMessaging() {
    var requests = new TopicExchange("voyager.community");
    var results = new TopicExchange("voyager.recommend");
    Queue dead = QueueBuilder.durable(PUBLISHING_QUEUE + ".dlq").build();
    Queue queue =
        QueueBuilder.durable(PUBLISHING_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(dead.getName())
            .build();
    // Không có consumer: message nằm đây tới khi hết hạn thì broker trả về hàng kết quả.
    Queue retry =
        QueueBuilder.durable(PUBLISHING_RETRY_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(PUBLISHING_QUEUE)
            .build();
    Queue commands =
        QueueBuilder.durable("recommend.publishing.q")
            .deadLetterExchange("")
            .deadLetterRoutingKey("recommend.publishing.q.dlq")
            .build();
    Queue changes =
        QueueBuilder.durable("recommend.posts.q")
            .singleActiveConsumer()
            .deadLetterExchange("")
            .deadLetterRoutingKey("recommend.posts.q.dlq")
            .build();
    return new Declarables(
        requests,
        results,
        dead,
        queue,
        retry,
        commands,
        changes,
        BindingBuilder.bind(queue).to(results).with("post.index.completed"),
        BindingBuilder.bind(queue).to(results).with("post.index.rejected"),
        BindingBuilder.bind(commands).to(requests).with("post.index.requested"),
        BindingBuilder.bind(changes).to(requests).with("post.index.changed"),
        BindingBuilder.bind(changes).to(requests).with("post.reaction.changed"),
        BindingBuilder.bind(changes).to(requests).with("post.comment.created"),
        BindingBuilder.bind(changes).to(requests).with("post.comment.deleted"));
  }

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
        BindingBuilder.bind(queue).to(exchange).with("social.friend.accepted"),
        BindingBuilder.bind(queue).to(exchange).with("social.friend.removed"),
        BindingBuilder.bind(queue).to(exchange).with("social.user.followed"),
        BindingBuilder.bind(queue).to(exchange).with("social.user.blocked"));
  }

  /** Khai cả queue của notification-service, để tín hiệu không bị bỏ khi bên đó chưa từng chạy. */
  @Bean
  Declarables signalMessaging() {
    var exchange = new TopicExchange("voyager.community");
    // Tín hiệu cũ quá 60 giây là vô ích (client nối lại thì tự lấy), nên không có DLQ.
    Queue queue = QueueBuilder.durable("notification.chat.q").ttl(60_000).build();
    return new Declarables(
        exchange,
        queue,
        BindingBuilder.bind(queue).to(exchange).with("signal.#"));
  }

  /**
   * Hàng của chuông, khai y hệt notification-service (ADR-006): event nằm chờ cả khi bên đó chưa
   * chạy lần nào. Hàng thử lại và DLQ do bên nhận khai.
   */
  @Bean
  Declarables postMessaging() {
    var exchange = new TopicExchange("voyager.community");
    Queue queue =
        QueueBuilder.durable("notification.post.q")
            .deadLetterExchange("")
            .deadLetterRoutingKey("notification.post.q.dlq")
            .build();
    return new Declarables(
        exchange,
        queue,
        BindingBuilder.bind(queue).to(exchange).with("post.reaction.changed"),
        BindingBuilder.bind(queue).to(exchange).with("post.comment.created"),
        BindingBuilder.bind(queue).to(exchange).with("post.comment.deleted"),
        BindingBuilder.bind(queue).to(exchange).with("post.mentioned"),
        BindingBuilder.bind(queue).to(exchange).with("post.content.removed"));
  }

  /**
   * Hàng nhận kết quả của media-worker, và hàng việc của nó khai giống hệt bên đó: yêu cầu gửi khi
   * worker chưa chạy không bị bỏ.
   */
  @Bean
  Declarables attachmentMessaging() {
    var requests = new TopicExchange("voyager.community");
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
        BindingBuilder.bind(resultsQueue).to(results).with("media.attachment.ready"),
        BindingBuilder.bind(resultsQueue).to(results).with("media.attachment.failed"),
        BindingBuilder.bind(work).to(requests).with("media.attachment.image.requested"),
        BindingBuilder.bind(work).to(requests).with("media.delete.requested"));
  }
}
