package vt.voyager.media_worker.adapter.outbound.messaging;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.entity.JpaOutboxEvent;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.repository.SpringDataOutboxRepository;
import vt.voyager.media_worker.domain.event.DomainEvent;
import vt.voyager.media_worker.domain.event.MediaAttachmentFailed;
import vt.voyager.media_worker.domain.event.MediaAttachmentReady;
import vt.voyager.media_worker.domain.event.MediaFailed;
import vt.voyager.media_worker.domain.event.MediaReady;
import vt.voyager.media_worker.domain.port.EventPublisherPort;
import vt.voyager.media_worker.domain.value.Requester;

@Component
@RequiredArgsConstructor
public class OutboxEventPublisherAdapter implements EventPublisherPort {
  private final SpringDataOutboxRepository outbox;
  private final JsonMapper json;
  private final Clock clock;

  @Override
  public void publish(DomainEvent event) {
    publish(event, null);
  }

  @Override
  public void publish(DomainEvent event, Requester requester) {
    String type =
        switch (event) {
          case MediaReady ignored -> "media.ready";
          case MediaFailed ignored -> "media.failed";
          case MediaAttachmentReady ignored -> "media.attachment.ready";
          case MediaAttachmentFailed ignored -> "media.attachment.failed";
        };
    outbox.save(
        new JpaOutboxEvent(
            UUID.randomUUID(),
            type,
            json.writeValueAsString(event),
            clock.instant(),
            null,
            requester));
  }
}
