package vt.voyager.messaging_service.adapter.configuration;

import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.ATTACHMENTS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.CONVERSATIONS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.INBOX;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.MESSAGES;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.OUTBOX;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.READ_STATES;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.REMOVED_CONVERSATIONS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.VIDEO_QUOTAS;

import com.mongodb.ReadConcern;
import com.mongodb.TransactionOptions;
import com.mongodb.WriteConcern;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.bson.UuidRepresentation;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
public class PersistenceConfig {
  private static final Duration REMEMBER = Duration.ofDays(30);

  /** Đi sau thiết lập của Spring Boot. MongoDB ngừng thì trả 503 sau 3 giây, không phải 30. */
  @Bean
  @Order(Ordered.LOWEST_PRECEDENCE)
  MongoClientSettingsBuilderCustomizer mongoSettings() {
    return settings ->
        settings
            .uuidRepresentation(UuidRepresentation.STANDARD)
            .applyToClusterSettings(it -> it.serverSelectionTimeout(3, TimeUnit.SECONDS))
            // Hết kết nối trong pool cũng vậy; mặc định chờ 2 phút.
            .applyToConnectionPoolSettings(it -> it.maxWaitTime(3, TimeUnit.SECONDS));
  }

  /** Giao dịch cần MongoDB chạy dạng replica set. */
  @Bean
  MongoTransactionManager transactionManager(MongoDatabaseFactory databases) {
    return new MongoTransactionManager(
        databases,
        TransactionOptions.builder()
            .readConcern(ReadConcern.SNAPSHOT)
            .writeConcern(WriteConcern.MAJORITY)
            .build());
  }

  @Bean
  TransactionTemplate transactionTemplate(PlatformTransactionManager transactions) {
    return new TransactionTemplate(transactions);
  }

  /**
   * Thay cho migration: chạy lại nhiều lần được, xong trước khi listener, API và job bắt đầu.
   * Unique index là lớp chặn cuối cho trùng lặp.
   */
  @Bean
  InitializingBean collections(MongoTemplate mongo) {
    return () -> {
      for (var name :
          List.of(
              CONVERSATIONS,
              READ_STATES,
              MESSAGES,
              ATTACHMENTS,
              VIDEO_QUOTAS,
              OUTBOX,
              INBOX,
              REMOVED_CONVERSATIONS)) {
        if (!mongo.collectionExists(name)) {
          mongo.createCollection(name);
        }
      }
      index(mongo, CONVERSATIONS, onlyWith("directKey", on("directKey").unique()));
      index(
          mongo,
          CONVERSATIONS,
          onlyWith("clientRequestId", on("createdBy", "clientRequestId").unique()));
      index(
          mongo,
          CONVERSATIONS,
          on("members.userId").on("lastMessageAt", Direction.DESC).on("_id", Direction.DESC));
      index(mongo, READ_STATES, on("conversationId", "userId").unique());
      index(mongo, READ_STATES, on("userId"));
      index(mongo, MESSAGES, on("conversationId", "seq").unique());
      index(
          mongo,
          MESSAGES,
          onlyWith(
              "clientMessageId", on("conversationId", "senderId", "clientMessageId").unique()));
      index(mongo, MESSAGES, on("changedAt", "_id"));
      index(
          mongo,
          ATTACHMENTS,
          onlyWith(
              "seq",
              on("conversationId").on("seq", Direction.DESC).on("position", Direction.DESC)));
      index(mongo, ATTACHMENTS, on("status", "requestedAt"));
      index(mongo, VIDEO_QUOTAS, on("uses.askedAt"));
      index(mongo, OUTBOX, on("createdAt"));
      index(mongo, INBOX, on("receivedAt").expire(REMEMBER));
      index(mongo, REMOVED_CONVERSATIONS, on("removedAt").expire(REMEMBER));
    };
  }

  private static void index(MongoTemplate mongo, String collection, Index index) {
    mongo.indexOps(collection).createIndex(index);
  }

  private static Index on(String... fields) {
    var index = new Index();
    for (var field : fields) {
      index.on(field, Direction.ASC);
    }
    return index;
  }

  /** Chỉ mục một phần: chỉ các document có trường này. */
  private static Index onlyWith(String field, Index index) {
    return index.partial(PartialIndexFilter.of(Criteria.where(field).exists(true)));
  }
}
