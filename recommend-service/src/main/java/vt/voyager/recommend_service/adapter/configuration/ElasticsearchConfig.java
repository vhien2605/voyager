package vt.voyager.recommend_service.adapter.configuration;

import co.elastic.clients.elasticsearch.ElasticsearchAsyncClient;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({PurgeProperties.class, RankingProperties.class})
public class ElasticsearchConfig {

  /** Để chờ có hạn từng lời gọi lúc tìm; dùng chung kết nối với client Spring Boot tạo. */
  @Bean
  ElasticsearchAsyncClient elasticsearchAsyncClient(ElasticsearchClient client) {
    return new ElasticsearchAsyncClient(client._transport(), client._transportOptions());
  }
}
