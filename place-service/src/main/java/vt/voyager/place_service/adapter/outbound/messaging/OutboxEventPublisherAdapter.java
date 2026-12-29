package vt.voyager.place_service.adapter.outbound.messaging;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.domain.event.DomainEvent;
import vt.voyager.place_service.domain.port.EventPublisherPort;

@Component
@RequiredArgsConstructor
public class OutboxEventPublisherAdapter implements EventPublisherPort {
  private final JdbcClient jdbc;
  private final JsonMapper json;
  private final Clock clock;
  private final RabbitOutboxRelay relay;

  @Override
  public void publish(DomainEvent event) {
    jdbc.sql(
            "insert into outbox_events (event_id, type, payload, created_at)"
                + " values (:id, :type, :payload, :at)")
        .param("id", UUID.randomUUID())
        .param("type", event.type())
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
