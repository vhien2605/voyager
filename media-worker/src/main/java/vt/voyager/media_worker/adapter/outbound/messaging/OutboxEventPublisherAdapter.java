package vt.voyager.media_worker.adapter.outbound.messaging;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.entity.JpaOutboxEvent;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.repository.SpringDataOutboxRepository;
import vt.voyager.media_worker.domain.event.DomainEvent;
import vt.voyager.media_worker.domain.event.MediaFailed;
import vt.voyager.media_worker.domain.event.MediaReady;
import vt.voyager.media_worker.domain.port.EventPublisherPort;

@Component
@RequiredArgsConstructor
public class OutboxEventPublisherAdapter implements EventPublisherPort {
  private final SpringDataOutboxRepository outbox;
  private final JsonMapper json;
  private final Clock clock;

  @Override
  public void publish(DomainEvent event) {
    String type =
        switch (event) {
          case MediaReady ignored -> "media.ready";
          case MediaFailed ignored -> "media.failed";
        };
    outbox.save(
        new JpaOutboxEvent(
            UUID.randomUUID(), type, json.writeValueAsString(event), clock.instant(), null));
  }
}
