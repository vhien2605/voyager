package vt.voyager.messaging_service.adapter.outbound.messaging;

import java.time.Clock;
import java.util.Date;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections;
import vt.voyager.messaging_service.domain.event.ConversationChanged;
import vt.voyager.messaging_service.domain.event.ConversationRemoved;
import vt.voyager.messaging_service.domain.event.DomainEvent;
import vt.voyager.messaging_service.domain.event.ImageRequested;
import vt.voyager.messaging_service.domain.event.MediaDeleteRequested;
import vt.voyager.messaging_service.domain.event.MessageChanged;
import vt.voyager.messaging_service.domain.event.MessageCreated;
import vt.voyager.messaging_service.domain.event.VideoRequested;
import vt.voyager.messaging_service.domain.port.EventPublisherPort;

@Component
@RequiredArgsConstructor
public class OutboxEventPublisherAdapter implements EventPublisherPort {
  private final MongoTemplate mongo;
  private final JsonMapper json;
  private final Clock clock;
  private final RabbitOutboxRelay relay;

  @Override
  public void publish(DomainEvent event) {
    String type =
        switch (event) {
          case MessageCreated ignored -> "chat.message.created";
          case MessageChanged ignored -> "chat.message.changed";
          case ConversationChanged ignored -> "chat.conversation.changed";
          case ConversationRemoved ignored -> "search.conversation.removed";
          case ImageRequested ignored -> "media.attachment.image.requested";
          case VideoRequested ignored -> "media.attachment.video.requested";
          case MediaDeleteRequested ignored -> "media.delete.requested";
        };
    // Cùng giao dịch với thay đổi nghiệp vụ, nên giao dịch chạy lại hay rollback thì event đi theo.
    mongo.insert(
        new Document("_id", UUID.randomUUID())
            .append("type", type)
            .append("payload", json.writeValueAsString(event))
            .append("createdAt", Date.from(clock.instant())),
        MongoCollections.OUTBOX);
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            relay.wake();
          }
        });
  }
}
