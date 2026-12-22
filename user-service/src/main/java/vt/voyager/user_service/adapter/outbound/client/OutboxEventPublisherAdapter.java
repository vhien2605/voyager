package vt.voyager.user_service.adapter.outbound.client;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaOutboxEvent;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataOutboxRepository;
import vt.voyager.user_service.domain.event.DomainEvent;
import vt.voyager.user_service.domain.event.MediaDeleteRequested;
import vt.voyager.user_service.domain.event.MediaUploadRequested;
import vt.voyager.user_service.domain.port.EventPublisherPort;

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
          case MediaUploadRequested ignored -> "media.upload.requested";
          case MediaDeleteRequested ignored -> "media.delete.requested";
        };
    outbox.save(
        new JpaOutboxEvent(
            UUID.randomUUID(), type, json.writeValueAsString(event), clock.instant(), null));
  }
}
