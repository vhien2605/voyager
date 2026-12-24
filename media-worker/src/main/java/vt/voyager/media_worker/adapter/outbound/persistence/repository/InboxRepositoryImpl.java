package vt.voyager.media_worker.adapter.outbound.persistence.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.repository.SpringDataOutboxRepository;
import vt.voyager.media_worker.domain.repository.InboxRepository;

@Repository
@RequiredArgsConstructor
public class InboxRepositoryImpl implements InboxRepository {
  private final SpringDataOutboxRepository jpa;

  @Override
  public boolean markReceived(UUID eventId) {
    return jpa.insertInbox(eventId) == 1;
  }

  @Override
  public boolean isReceived(UUID eventId) {
    return jpa.hasInbox(eventId);
  }
}
