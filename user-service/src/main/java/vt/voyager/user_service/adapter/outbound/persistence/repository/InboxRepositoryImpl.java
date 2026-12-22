package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataOutboxRepository;
import vt.voyager.user_service.domain.repository.InboxRepository;

@Repository
@RequiredArgsConstructor
public class InboxRepositoryImpl implements InboxRepository {
  private final SpringDataOutboxRepository jpa;

  @Override
  public boolean markReceived(UUID eventId) {
    return jpa.insertInbox(eventId) == 1;
  }
}
