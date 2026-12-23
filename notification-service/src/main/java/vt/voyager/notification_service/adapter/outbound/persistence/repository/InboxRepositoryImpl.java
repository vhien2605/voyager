package vt.voyager.notification_service.adapter.outbound.persistence.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.notification_service.domain.repository.InboxRepository;

@Repository
@RequiredArgsConstructor
public class InboxRepositoryImpl implements InboxRepository {
  private final JdbcTemplate jdbc;

  @Override
  public boolean markReceived(UUID eventId) {
    return jdbc.update(
            "insert into inbox_messages (event_id) values (?) on conflict do nothing", eventId)
        == 1;
  }
}
