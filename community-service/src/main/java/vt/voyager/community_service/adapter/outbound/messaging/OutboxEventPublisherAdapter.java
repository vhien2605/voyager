package vt.voyager.community_service.adapter.outbound.messaging;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.community_service.domain.event.ContentRemoved;
import vt.voyager.community_service.domain.event.CommentCreated;
import vt.voyager.community_service.domain.event.CommentsDeleted;
import vt.voyager.community_service.domain.event.DomainEvent;
import vt.voyager.community_service.domain.event.ImageRequested;
import vt.voyager.community_service.domain.event.MediaDeleteRequested;
import vt.voyager.community_service.domain.event.PostIndexChanged;
import vt.voyager.community_service.domain.event.PostIndexRequested;
import vt.voyager.community_service.domain.event.PostMentioned;
import vt.voyager.community_service.domain.event.PostReactionChanged;
import vt.voyager.community_service.domain.event.VideoRequested;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.event.PostFilesChanged;

@Component
@RequiredArgsConstructor
public class OutboxEventPublisherAdapter implements EventPublisherPort {
  private final JdbcClient jdbc;
  private final JsonMapper json;
  private final Clock clock;
  private final RabbitOutboxRelay relay;

  @Override
  public void publish(DomainEvent event) {
    String type =
        switch (event) {
          case ImageRequested ignored -> "media.attachment.image.requested";
          case VideoRequested ignored -> "media.attachment.video.requested";
          case MediaDeleteRequested ignored -> "media.delete.requested";
          case ContentRemoved ignored -> "post.content.removed";
          case CommentCreated ignored -> "post.comment.created";
          case CommentsDeleted ignored -> "post.comment.deleted";
          case PostFilesChanged ignored -> "signal.post.changed";
          case PostMentioned ignored -> "post.mentioned";
          case PostReactionChanged ignored -> "post.reaction.changed";
          case PostIndexRequested ignored -> "post.index.requested";
          case PostIndexChanged ignored -> "post.index.changed";
        };
    jdbc.sql(
            "insert into outbox_events (event_id, type, payload, created_at)"
                + " values (:id, :type, :payload, :at)")
        .param("id", UUID.randomUUID())
        .param("type", type)
        .param("payload", json.writeValueAsString(event))
        .param("at", clock.instant().atOffset(ZoneOffset.UTC))
        .update();
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            relay.wake();
          }
        });
  }
}
