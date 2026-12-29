package vt.voyager.user_service.adapter.outbound.messaging;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaOutboxEvent;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataOutboxRepository;
import vt.voyager.user_service.domain.event.DomainEvent;
import vt.voyager.user_service.domain.event.FriendAccepted;
import vt.voyager.user_service.domain.event.FriendRemoved;
import vt.voyager.user_service.domain.event.FriendRequestClosed;
import vt.voyager.user_service.domain.event.FriendRequested;
import vt.voyager.user_service.domain.event.MediaDeleteRequested;
import vt.voyager.user_service.domain.event.MediaUploadRequested;
import vt.voyager.user_service.domain.event.UserBlocked;
import vt.voyager.user_service.domain.event.UserFollowed;
import vt.voyager.user_service.domain.event.UserLockChanged;
import vt.voyager.user_service.domain.event.UserSearchChanged;
import vt.voyager.user_service.domain.port.EventPublisherPort;

@Component
@RequiredArgsConstructor
public class OutboxEventPublisherAdapter implements EventPublisherPort {
  private final SpringDataOutboxRepository outbox;
  private final JsonMapper json;
  private final Clock clock;
  private final RabbitOutboxRelay relay;

  @Override
  public void publish(DomainEvent event) {
    String type =
        switch (event) {
          case MediaUploadRequested ignored -> "media.upload.requested";
          case MediaDeleteRequested ignored -> "media.delete.requested";
          case FriendRequested ignored -> "social.friend.requested";
          case FriendRequestClosed ignored -> "social.friend.request-closed";
          case FriendAccepted ignored -> "social.friend.accepted";
          case FriendRemoved ignored -> "social.friend.removed";
          case UserFollowed ignored -> "social.user.followed";
          case UserBlocked ignored -> "social.user.blocked";
          case UserSearchChanged ignored -> "user.search.changed";
          case UserLockChanged ignored -> "user.lock.changed";
        };
    outbox.save(
        new JpaOutboxEvent(
            UUID.randomUUID(), type, json.writeValueAsString(event), clock.instant(), null));
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            relay.wake();
          }
        });
  }
}
