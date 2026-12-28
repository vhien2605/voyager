package vt.voyager.place_service.adapter.configuration;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
public class MessagingConfig {

  @Bean
  TopicExchange placeExchange() {
    return new TopicExchange("voyager.place");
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
