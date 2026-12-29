package vt.voyager.media_worker.adapter.configuration;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Khai cả queue của bên nhận kết quả, giống hệt user-service, để kết quả không bị bỏ khi bên kia
 * chưa chạy lần nào.
 */
@Configuration
@EnableConfigurationProperties(RetryProperties.class)
public class MessagingConfig {
  public static final String WORK_QUEUE = "media.q";
  public static final String RETRY_QUEUE = WORK_QUEUE + ".retry";
  public static final String VIDEO_QUEUE = "media.video.q";
  public static final String VIDEO_RETRY_QUEUE = VIDEO_QUEUE + ".retry";

  @Bean
  Declarables mediaMessaging() {
    var requests = new TopicExchange("voyager.user");
    var results = new TopicExchange("voyager.media");
    Queue work = durable(WORK_QUEUE);
    // Không có consumer: message nằm đây tới khi hết hạn thì broker trả về hàng việc.
    Queue retry =
        QueueBuilder.durable(RETRY_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(WORK_QUEUE)
            .build();
    Queue workDead = QueueBuilder.durable("media.q.dlq").build();
    Queue reply = durable("user.media-result.q");
    Queue replyDead = QueueBuilder.durable("user.media-result.q.dlq").build();
    Binding upload = BindingBuilder.bind(work).to(requests).with("media.upload.requested");
    Binding delete = BindingBuilder.bind(work).to(requests).with("media.delete.requested");
    Binding ready = BindingBuilder.bind(reply).to(results).with("media.ready");
    Binding failed = BindingBuilder.bind(reply).to(results).with("media.failed");
    return new Declarables(
        requests, results, work, retry, workDead, reply, replyDead, upload, delete, ready, failed);
  }

  /** File của tin nhắn: khai giống hệt community-service. */
  @Bean
  Declarables attachmentMessaging() {
    var requests = new TopicExchange("voyager.community");
    var results = new TopicExchange("voyager.media");
    Queue work = durable(WORK_QUEUE);
    Queue reply = durable("community.media-result.q");
    Queue replyDead = QueueBuilder.durable("community.media-result.q.dlq").build();
    return new Declarables(
        requests,
        reply,
        replyDead,
        BindingBuilder.bind(work).to(requests).with("media.attachment.image.requested"),
        BindingBuilder.bind(work).to(requests).with("media.delete.requested"),
        BindingBuilder.bind(reply).to(results).with("media.attachment.ready"),
        BindingBuilder.bind(reply).to(results).with("media.attachment.failed"));
  }

  /** File của tin nhắn từ messaging-service; kết quả về hàng riêng, khai giống hệt bên đó. */
  @Bean
  Declarables messagingServiceMessaging() {
    var requests = new TopicExchange("voyager.messaging");
    var results = new TopicExchange("voyager.media");
    Queue work = durable(WORK_QUEUE);
    Queue video = durable(VIDEO_QUEUE);
    Queue reply = durable("messaging.media-result.q");
    Queue replyDead = QueueBuilder.durable("messaging.media-result.q.dlq").build();
    return new Declarables(
        requests,
        reply,
        replyDead,
        BindingBuilder.bind(work).to(requests).with("media.attachment.image.requested"),
        BindingBuilder.bind(work).to(requests).with("media.delete.requested"),
        BindingBuilder.bind(video).to(requests).with("media.attachment.video.requested"),
        BindingBuilder.bind(reply).to(results).with("media.attachment.ready.messaging"),
        BindingBuilder.bind(reply).to(results).with("media.attachment.failed.messaging"));
  }

  /** Ảnh của đánh giá từ place-service, không có video; khai giống hệt bên đó. */
  @Bean
  Declarables placeServiceMessaging() {
    var requests = new TopicExchange("voyager.place");
    var results = new TopicExchange("voyager.media");
    Queue work = durable(WORK_QUEUE);
    Queue reply = durable("place.media-result.q");
    Queue replyDead = QueueBuilder.durable("place.media-result.q.dlq").build();
    return new Declarables(
        requests,
        reply,
        replyDead,
        BindingBuilder.bind(work).to(requests).with("media.attachment.image.requested"),
        BindingBuilder.bind(work).to(requests).with("media.delete.requested"),
        BindingBuilder.bind(reply).to(results).with("media.attachment.ready.place"),
        BindingBuilder.bind(reply).to(results).with("media.attachment.failed.place"));
  }

  /**
   * Video có hàng riêng để ảnh và lệnh xoá không phải chờ. Exchange, hàng việc, DLQ và binding khai
   * giống hệt community-service.
   */
  @Bean
  Declarables videoMessaging() {
    var requests = new TopicExchange("voyager.community");
    Queue work = durable(VIDEO_QUEUE);
    Queue retry =
        QueueBuilder.durable(VIDEO_RETRY_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(VIDEO_QUEUE)
            .build();
    Queue dead = QueueBuilder.durable(VIDEO_QUEUE + ".dlq").build();
    return new Declarables(
        requests,
        work,
        retry,
        dead,
        BindingBuilder.bind(work).to(requests).with("media.attachment.video.requested"));
  }

  private static Queue durable(String name) {
    return QueueBuilder.durable(name)
        .deadLetterExchange("")
        .deadLetterRoutingKey(name + ".dlq")
        .build();
  }
}
