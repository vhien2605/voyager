package vt.voyager.messaging_service.adapter;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import java.time.Clock;
import java.util.List;
import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.testcontainers.mongodb.MongoDBContainer;
import vt.voyager.messaging_service.adapter.configuration.PersistenceConfig;
import vt.voyager.messaging_service.adapter.inbound.facade.ConversationTurns;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.AttachmentQueryAdapter;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.AttachmentRepositoryImpl;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.ConversationQueryAdapter;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.ConversationRepositoryImpl;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.MessageFeedQueryAdapter;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.MessageQueryAdapter;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.MessageRepositoryImpl;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.SearchQueryAdapter;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.VideoQuotaRepositoryImpl;

/** MongoDB thật dạng replica set, chỉ phần lưu trữ, không cả ứng dụng. */
final class MongoTestSupport {
  static final MongoDBContainer MONGO = new MongoDBContainer("mongo:7").withReplicaSet();

  static {
    MONGO.start();
  }

  private MongoTestSupport() {}

  /** Mỗi lần gọi giống một lần service khởi động trên database này. */
  static AnnotationConfigApplicationContext start(String database) {
    var context = new AnnotationConfigApplicationContext();
    context.registerBean("databaseName", String.class, () -> database);
    context.register(
        Client.class,
        PersistenceConfig.class,
        ConversationRepositoryImpl.class,
        MessageRepositoryImpl.class,
        AttachmentRepositoryImpl.class,
        VideoQuotaRepositoryImpl.class,
        ConversationQueryAdapter.class,
        MessageQueryAdapter.class,
        AttachmentQueryAdapter.class,
        SearchQueryAdapter.class,
        MessageFeedQueryAdapter.class,
        ConversationTurns.class);
    context.refresh();
    return context;
  }

  // TestConfiguration: để ứng dụng trong test khác không quét nhầm các bean này.
  @TestConfiguration
  static class Client {
    @Bean
    Clock clock() {
      return Clock.systemUTC();
    }

    @Bean
    MongoClient mongoClient(List<MongoClientSettingsBuilderCustomizer> customizers) {
      var settings =
          MongoClientSettings.builder()
              .applyConnectionString(new ConnectionString(MONGO.getReplicaSetUrl()));
      customizers.forEach(it -> it.customize(settings));
      return MongoClients.create(settings.build());
    }

    @Bean
    MongoDatabaseFactory databases(MongoClient client, String databaseName) {
      return new SimpleMongoClientDatabaseFactory(client, databaseName);
    }

    @Bean
    MongoTemplate mongoTemplate(MongoDatabaseFactory databases) {
      return new MongoTemplate(databases);
    }
  }
}
