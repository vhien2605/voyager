package vt.voyager.recommend_service.adapter.configuration;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.amqp.core.Declarable;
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

  public static final String PUBLISHING_QUEUE = "recommend.publishing.q";
  public static final String PUBLISHING_RETRY_QUEUE = PUBLISHING_QUEUE + ".retry";
  public static final String POSTS_QUEUE = "recommend.posts.q";
  public static final String POSTS_RETRY_QUEUE = POSTS_QUEUE + ".retry";
  public static final String REPLY_EXCHANGE = "voyager.recommend";
  public static final String PEOPLE_QUEUE = "recommend.people.q";
  public static final String PEOPLE_RETRY_QUEUE = PEOPLE_QUEUE + ".retry";
  private static final String COMMUNITY_QUEUE = "community.publishing.q";

  private static final Duration BATCH_WAIT = Duration.ofMillis(200);
  /** Lệnh Saga có người đang chờ: chỉ gom những lệnh đã nằm sẵn trong hàng. */
  private static final Duration COMMAND_WAIT = Duration.ofMillis(20);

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

  @Bean
  Declarables postMessaging() {
    var exchange = new TopicExchange("voyager.community");
    var replies = new TopicExchange(REPLY_EXCHANGE);
    Queue commands = work(PUBLISHING_QUEUE).build();
    Queue posts = work(POSTS_QUEUE).singleActiveConsumer().build();
    // Khai hộ community-service để câu trả lời không mất khi nó chưa từng chạy; tham số phải giống.
    Queue answers = work(COMMUNITY_QUEUE).build();
    var declared =
        new ArrayList<Declarable>(
            List.of(
                exchange,
                replies,
                commands,
                posts,
                answers,
                QueueBuilder.durable(PUBLISHING_QUEUE + ".dlq").build(),
                QueueBuilder.durable(POSTS_QUEUE + ".dlq").build(),
                retry(PUBLISHING_QUEUE),
                retry(POSTS_QUEUE),
                BindingBuilder.bind(commands).to(exchange).with("post.index.requested"),
                BindingBuilder.bind(answers).to(replies).with("post.index.completed"),
                BindingBuilder.bind(answers).to(replies).with("post.index.rejected")));
    for (String type :
        List.of(
            "post.index.changed",
            "post.reaction.changed",
            "post.comment.created",
            "post.comment.deleted")) {
      declared.add(BindingBuilder.bind(posts).to(exchange).with(type));
    }
    return new Declarables(declared);
  }

  @Bean
  Declarables peopleMessaging() {
    var exchange = new TopicExchange("voyager.user");
    Queue people = work(PEOPLE_QUEUE).singleActiveConsumer().build();
    return new Declarables(
        exchange,
        people,
        QueueBuilder.durable(PEOPLE_QUEUE + ".dlq").build(),
        retry(PEOPLE_QUEUE),
        BindingBuilder.bind(people).to(exchange).with("user.search.changed"));
  }

  private static QueueBuilder work(String name) {
    return QueueBuilder.durable(name)
        .deadLetterExchange("")
        .deadLetterRoutingKey(name + ".dlq");
  }

  /** Không có consumer: message nằm đây tới khi hết hạn thì broker trả về hàng việc. */
  private static Queue retry(String name) {
    return QueueBuilder.durable(name + ".retry")
        .deadLetterExchange("")
        .deadLetterRoutingKey(name)
        .build();
  }

  /** Gom lô tới đủ số hoặc 200 mili giây; Spring Boot không có thuộc tính cho thời gian này. */
  @Bean
  ContainerCustomizer<SimpleMessageListenerContainer> batchWait() {
    return container -> {
      var wait =
          Arrays.asList(container.getQueueNames()).contains(PUBLISHING_QUEUE)
              ? COMMAND_WAIT
              : BATCH_WAIT;
      container.setReceiveTimeout(wait.toMillis());
      container.setBatchReceiveTimeout(wait.toMillis());
    };
  }
}
