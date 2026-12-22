package vt.voyager.media_worker.adapter.configuration;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Khai cả queue của bên nhận kết quả, giống hệt user-service, để kết quả không bị bỏ khi bên kia
 * chưa chạy lần nào.
 */
@Configuration
public class MessagingConfig {

  @Bean
  Declarables mediaMessaging() {
    var requests = new TopicExchange("voyager.user");
    var results = new TopicExchange("voyager.media");
    Queue work = durable("media.q");
    Queue workDead = QueueBuilder.durable("media.q.dlq").build();
    Queue reply = durable("user.media-result.q");
    Queue replyDead = QueueBuilder.durable("user.media-result.q.dlq").build();
    Binding upload = BindingBuilder.bind(work).to(requests).with("media.upload.requested");
    Binding delete = BindingBuilder.bind(work).to(requests).with("media.delete.requested");
    Binding ready = BindingBuilder.bind(reply).to(results).with("media.ready");
    Binding failed = BindingBuilder.bind(reply).to(results).with("media.failed");
    return new Declarables(
        requests, results, work, workDead, reply, replyDead, upload, delete, ready, failed);
  }

  private static Queue durable(String name) {
    return QueueBuilder.durable(name)
        .deadLetterExchange("")
        .deadLetterRoutingKey(name + ".dlq")
        .build();
  }
}
